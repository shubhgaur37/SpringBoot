# AuthorService — Reactive programming, functional WebFlux and R2DBC

A progressive learning reference based on this service's implementation. Start here for the fundamentals, functional endpoints and persistence. The Bookstore companion README develops the same ideas further through WebClient, retries and distributed consistency. Code excerpts are from this project unless explicitly marked as illustrative. Review findings at the end are not implemented changes.

## Contents

1. [Reactive foundations](#1-reactive-foundations)
2. [Composing publishers](#2-composing-publishers)
3. [Lazy fallbacks and author creation](#3-lazy-fallbacks-and-author-creation)
4. [Functional WebFlux](#4-functional-webflux)
5. [Validation](#5-validation)
6. [Error handling and response boundaries](#6-error-handling-and-response-boundaries)
7. [R2DBC and composite keys](#7-r2dbc-and-composite-keys)
8. [SQL joins, modifying queries and indexes](#8-sql-joins-modifying-queries-and-indexes)
9. [Concurrency, idempotency and transactions](#9-concurrency-idempotency-and-transactions)
10. [Review findings — not implemented](#10-review-findings--not-implemented)
11. [Official references](#11-official-references)

## 1. Reactive foundations

A publisher represents a source of values or completion. It is not itself the value. Reactor implements Reactive Streams, a contract for communicating data, failure and demand between a publisher and subscriber.

| Type | Possible successful result | Project example |
| --- | --- | --- |
| `Mono<Author>` | Zero or one author | `findById(id)` |
| `Flux<Author>` | Zero to many authors | `findAll()` |
| `Mono<Void>` | Completion without a value | `deleteById(id)` |
| `Mono<List<AuthorDTO>>` | One list, possibly empty | `collectList()` |

Any of these can fail. `Mono.empty()` is a successful empty completion, not an error. Reactive Streams does not allow `null` as an emitted value.

```mermaid
sequenceDiagram
    participant W as WebFlux subscriber
    participant P as Reactor pipeline
    participant R as R2DBC source
    W->>P: subscribe
    P->>R: subscribe
    R-->>P: onSubscribe
    P-->>W: onSubscribe
    W->>P: request(n)
    P->>R: demand (may be adjusted)
    R-->>P: onNext (if available)
    P-->>W: onNext (transformed)
    R-->>P: onComplete or onError
    P-->>W: terminal signal
```

Backpressure means a subscriber can request how many values it is ready to receive. Operators may prefetch or reshape demand, and a driver or transport may buffer; this is not a promise of one SQL/network operation per item. Cancellation goes upstream and asks the source to stop; it does not necessarily undo work already performed.

### Assembly versus execution

```java
return authorRepository.findById(id)
        .switchIfEmpty(Mono.error(new ResourceNotFoundException("Author", id.toString())))
        .map(AuthorDTO::fromAuthor);
```

At assembly time Java evaluates the arguments and builds the pipeline; in this example the exception object is constructed immediately. At subscription time, the cold repository publisher runs its database operation and emits signals. The mapper runs only if an author arrives. If none arrives, `switchIfEmpty` subscribes to the error publisher, which emits the exception. A second subscription can execute the query again.

```
Assembly:   findById(...) -> switchIfEmpty(...) -> map(...)
                           (build a description of work)
Subscription: database query -> Author -> AuthorDTO -> complete
                           or empty -> onError
```

WebFlux subscribes to the endpoint result and coordinates body writing; the operators subscribe to composed sources internally. Do not call `subscribe()` or `block()` inside a normal service pipeline just to make it run. A detached subscription loses the normal response/error flow and may lose transaction context.

Reactive does not mean every operation is asynchronous or uses a different thread. A simple conversion or validation can execute synchronously on the thread delivering the signal. Non-blocking I/O frees the event-loop thread while waiting; CPU-heavy work and blocking JDBC/file calls can still obstruct it.

## 2. Composing publishers

### Java functional interfaces and types

```java
@FunctionalInterface
interface Function<T, R> {
    R apply(T t);
}
```

`T` is the input type and `R` the result type. A method reference such as `AuthorDTO::fromAuthor` is a function from `Author` to `AuthorDTO`. `Supplier<T>` has `T get()` and takes no input; `Predicate<T>` has `boolean test(T t)`; `Consumer<T>` has `void accept(T t)`. `BiFunction<T,U,R>` has `R apply(T t, U u)`. A generic method such as `<T> Mono<T> validate(T request)` preserves the input type. `? super T` allows a function accepting T or a supertype; `? extends R` allows a returned R subtype.

### `map()` vs `flatMap()`

| Operator | Function returns | Result |
| --- | --- | --- |
| `Mono<T>.map` | `R` | `Mono<R>` |
| `Mono<T>.flatMap` | `Mono<? extends R>` | `Mono<R>` |
| `Flux<T>.map` | `R` | `Flux<R>` |
| `Flux<T>.flatMap` | `Publisher<? extends R>` | `Flux<R>` (inner results may interleave) |

Simplified signatures for Mono: `<R> Mono<R> map(Function<? super T, ? extends R> mapper)` and `<R> Mono<R> flatMap(Function<? super T, ? extends Mono<? extends R>> transformer)`.

From `AuthorHandler.getAuthorById`:

```java
return Mono.just(request.pathVariable("id"))
        .map(id -> Long.valueOf(id))
        .flatMap(id -> authorService.getAuthorById(id))
        .flatMap(authorDTO -> ServerResponse.ok().bodyValue(authorDTO));
```

```
Mono<String>  --map(String -> Long)--> Mono<Long>
Mono<Long>    --flatMap(Long -> Mono<AuthorDTO>)--> Mono<AuthorDTO>
Mono<AuthorDTO> --flatMap(DTO -> Mono<ServerResponse>)--> Mono<ServerResponse>
```

```mermaid
sequenceDiagram
    participant O as Outer Mono
    participant F as flatMap
    participant I as Inner repository/service Mono
    participant D as Downstream
    O-->>F: onNext(id)
    F->>I: Invoke mapper and subscribe to returned Mono
    I-->>F: onNext(author)
    F-->>D: onNext(author)
    I-->>F: onComplete
    F-->>D: onComplete (when composition completes)
```

Using `map(id -> authorService.getAuthorById(id))` would produce `Mono<Mono<AuthorDTO>>`. The inner publisher becomes a value, not automatically executed by `map`. `flatMap` composes it without blocking. Exceptions thrown by ordinary mapper functions generally become error signals.

### Completion-dependent operations

The delete method returns `Mono<Void>`. A `flatMap` callback needs an `onNext` value; no value arrives, so it would not construct the response in that callback.

```java
return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("id")))
        .flatMap(id -> authorService.deleteAuthorById(id))
        .then(ServerResponse.noContent().build());
```

| Operator | Meaning |
| --- | --- |
| `then()` | Discard values, relay completion/failure as `Mono<Void>` |
| `then(Mono<V>)` | Subscribe to the next Mono on successful completion |
| `thenReturn(V)` | Emit V after successful completion |
| `zipWith(Mono<U>)` | Combine two emitted values into a `Tuple2<T,U>` |

`then` does not wait by blocking a thread. Its argument is still constructed at assembly time unless deferred. If upstream fails, the next publisher is not subscribed to. In `linkBookToAuthor`, `zipWith` combines the two parsed IDs, and `getT1()`/`getT2()` give the author/book ID. Both sources must emit a value; an empty source can produce empty completion rather than a tuple. `zipWith` does not itself promise parallel threads.

## 3. Lazy fallbacks and author creation

```java
return authorRepository.findByAuthorName(authorDTO.authorName())
        .switchIfEmpty(Mono.defer(() ->
                authorRepository.save(Author.fromAuthorDTO(authorDTO))))
        .map(author -> AuthorDTO.fromAuthor(author));
```

The goal is to return an existing author if present and insert a new author otherwise. `switchIfEmpty` reacts to successful completion with no values, not errors. Its fallback publisher is subscribed to only when needed.

| Without `defer` | With `defer` (current code) |
| --- | --- |
| `switchIfEmpty(repo.save(toEntity(dto)))` | `switchIfEmpty(Mono.defer(() -> repo.save(toEntity(dto))))` |
| Java constructs the entity and calls `save` while assembling | Java constructs only the deferred wrapper |
| The cold database operation still waits for subscription | Entity conversion and `save` invocation happen on fallback subscription |

```mermaid
flowchart TD
    A[Subscribe to findByAuthorName] --> B{Author emitted?}
    B -->|Yes| C[Map existing Author to DTO]
    B -->|Empty completion| D[Subscribe to deferred fallback]
    D --> E[Construct entity and invoke save]
    E --> F[Insert and emit saved Author]
    F --> G[Map saved Author to DTO]
    B -->|Error| H[Propagate error]
    E -->|Error| H
```

`Mono.just(expression)` evaluates the expression immediately, even if nobody subscribes. `Mono.fromSupplier(() -> expression)` evaluates a value-producing function at subscription (null becomes empty; an ordinary thrown exception becomes an error signal). `Mono.defer(() -> publisher)` invokes a publisher-producing function per subscription. `Mono.error(() -> new Exception(...))` can also delay exception allocation. `Mono.just(request.pathVariable("id"))` in the handler still evaluates the path lookup immediately; its numeric conversion is safely inside `map`. A supplier defers both operations. Neither supplier nor defer automatically moves blocking work to another scheduler.

## 4. Functional WebFlux

Spring WebFlux supports annotated controllers (Bookstore) and functional endpoints (this service). Both use the same reactive infrastructure, codecs and non-blocking server model.

```
HTTP request -> RouterFunction -> HandlerFunction -> Service -> Repository -> DB
HTTP response <- response writer <- ServerResponse <- reactive results
```

`HandlerFunction<T extends ServerResponse>` has `Mono<T> handle(ServerRequest request)`. Router predicates match a path, HTTP method or headers, then select the handler. `ServerRequest` exposes path/query parameters, headers and body; `ServerResponse` describes status, headers and body. The router decides **which** function; the handler decides **how** to interpret the request/response; services implement business rules; repositories handle data. `RouterFunctions.route().path("/authors", ...)` groups routes; `@Bean` exposes the router to WebFlux. Route ordering matters when predicates overlap.

Actual routes:

| Method and route | Response intention |
| --- | --- |
| `GET /authors` | JSON list |
| `GET /authors/{id}` | Author |
| `POST /authors` | Create or return existing author, 201 |
| `DELETE /authors/{id}` | 204 after completion |
| `GET /authors/books/{bookId}` | Authors for book, JSON list |
| `GET /authors/books/{bookId}/stream` | Authors for book, SSE |
| `POST /authors/{authorId}/books/{bookId}` | Association DTO, 200 |

`getAllAuthorsStream` exists but is not registered in the router. The separate book-author batch/stream routes share `getAuthorsByBookId(request, mediaType)`. Its extra argument requires a lambda rather than a single-argument method reference:

```java
builder.GET("/books/{bookId}", request ->
        authorHandler.getAuthorsByBookId(request, MediaType.APPLICATION_JSON));
```

(The actual source uses additional parentheses.) The lambda is called when a matching request arrives, not at router bean construction. A switch selects JSON, SSE or an unsupported-type 406 branch; the current router passes only the supported constants. This is explicit route-based representation selection, not full negotiation from the client's `Accept` header.

### Request and response bodies

`request.bodyToMono(AuthorDTO.class)` decodes request bytes with WebFlux message readers (usually JSON). `bodyValue(dto)` encodes an existing value with message writers. `body(publisher, AuthorDTO.class)` supplies a publisher of elements and its element type, not a precomputed object. Both return `Mono<ServerResponse>`; the response object is not proof that bytes have been written.

| Batch | Streaming (SSE) |
| --- | --- |
| `Flux<AuthorDTO>.collectList()` -> `Mono<List<AuthorDTO>>` | Pass `Flux<AuthorDTO>` to `body` with `TEXT_EVENT_STREAM` |
| Wait for completion before building JSON list | Writer can send elements as available |
| Buffers all items in memory | Incremental delivery, subject to buffering and demand |
| Errors before response construction can be mapped to a different status | Once headers/body are committed, status cannot be replaced |

```
Batch:    a ---- b ---- c ---- complete -> [a,b,c] -> response
SSE:      response -> data:a -> data:b -> data:c -> complete
```

`delayElements(Duration.ofSeconds(1))` in `getAllAuthorsStream` demonstrates non-blocking delayed delivery; it is not a database optimization. `collectList()` returns an empty list for an empty Flux unless a preceding operator changes that into an error. Streaming is about delivery and representation, not a guarantee that the driver never buffers. See the error boundary in section 6.

## 5. Validation

DTO records carry Jakarta Bean Validation constraints: `@Null` rejects client-supplied IDs, `@NotBlank` rejects null/empty/whitespace strings, `@Size` limits lengths, and `@NotNull` requires mapping IDs. Constraints describe rules; some component must invoke validation. Functional routing does not automatically validate the decoded DTO in the same way as `@Valid @RequestBody` on a controller.

```java
return request.bodyToMono(AuthorDTO.class)
        .flatMap(authorDTO -> validator.validate(authorDTO))
        .flatMap(authorService::createAuthor)
        .flatMap(authorDTO -> ServerResponse.status(HttpStatus.CREATED).bodyValue(authorDTO));
```

`RequestValidator.validate(T request)` calls Jakarta `Validator.validate`, gets `Set<ConstraintViolation<T>>`, and creates a `Map<String,String>` using `Collectors.toMap`. The key is the property path, the value is its message, and the merge function combines multiple violations for one field instead of throwing a duplicate-key error. It returns `Mono.error(new ValidationException(errors.toString()))` on failure or `Mono.just(request)` on success. Java Stream here processes an existing finite collection synchronously; it is not a Reactor Flux. Ordering of the map/messages is not guaranteed. The actual validation is synchronous and lightweight for these DTOs; wrapping it does not make arbitrary blocking validators safe.

The call inside `flatMap` defers validation until a decoded DTO is emitted. An empty body may bypass the mapper; malformed JSON fails at decoding before validation. These are separate cases. `AuthorBookDTO` is not used as a request body for the path-based linking route, so its annotations do not validate path IDs automatically. Business rules (uniqueness, existence) are distinct from request shape validation.

## 6. Error handling and response boundaries

`Mono.error(exception)` is a failed publisher; `Mono.just(exception)` emits the exception **as a value**. The latter is not failure unless an API such as WebClient's `onStatus` interprets the value as a throwable. Regular `try/catch` around assembling or subscribing cannot catch a later asynchronous error signal. It can catch synchronous Java exceptions during that operation; use reactive operators to handle publisher failures.

| Operator | Effect on the error |
| --- | --- |
| `doOnError` | Observes for logging; ordinarily relays original error |
| `onErrorMap` | Transforms to another Throwable; still fails |
| `onErrorResume` | Subscribes to fallback; may recover or fail again |
| `switchIfEmpty` | Handles empty success only |

The Bookstore README expands the signatures, chaining examples and retry interaction. Value operators are skipped for an error until a successful recovery. More than one matching error operator can execute if the failure continues downstream.

### Router errors versus application-wide errors

`AuthorRouter` registers `builder.onError(ValidationException.class, ...)` and `onError(NumberFormatException.class, ...)`, constructing a 400 response with `ApiError`. These are filters scoped to the routes built by the nested builder, not just the route immediately above them. They handle matching errors in the handler invocation/result stage; registration order matters for overlapping filters. A synchronous exception thrown before the handler returns its publisher can escape an operator-based filter; moving conversion into `map`/`fromSupplier` makes numeric errors part of the returned pipeline.

```mermaid
flowchart TD
    A[Route selected] --> B[Handler result Mono]
    B -->|Matching error signal| C[Router onError filter]
    C -->|Successful recovery| D[Write 400 response]
    B -->|Unmatched error| E[WebExceptionHandler / Boot error infrastructure]
    C -->|Recovery fails| E
    B -->|ServerResponse emitted| F[Write body publisher]
    F -->|Error during write| E
    E --> G{Response already committed?}
    G -->|No| H[May render error response]
    G -->|Yes| I[Cannot replace status; terminate or handle stream failure]
```

`@RestControllerAdvice` / `@ExceptionHandler` serve the annotated controller model. The `GlobalExceptionHandler` in AuthorService declares 404 and 400 mappings, but **does not automatically handle functional routes**. An unmatched functional error needs a suitable `WebExceptionHandler`/Boot error handler or an explicit route filter. For example, an empty result in `getAuthorByBookId` becomes `ResourceNotFoundException`; do not assume the current functional route returns 404. For batch, `collectList()` occurs before building the response, so errors reach the handler result stage. For SSE, the service Flux is supplied as the body, so its failure may occur after the route filter completes; even a global handler cannot change committed headers.

For annotated endpoints, the controller adapter selects a matching exception handler (specific matches are preferred within an advice, with advice ordering and cause matching relevant). `Mono<ResponseEntity<ApiError>>` is valid; wrapping an already-created response in `Mono.just` is not asynchronous work. See Bookstore for `WebExchangeBindException` versus `MethodArgumentNotValidException` and other request-validation cases.

## 7. R2DBC and composite keys

R2DBC is reactive relational connectivity; JDBC is ordinarily blocking. Spring Data R2DBC maps objects to relational rows and exposes repository operations returning publishers. It is not JPA/Hibernate: it does not provide a JPA persistence context, lazy-loading proxies, automatic dirty checking or relationship cascades. Database-side foreign-key cascades are separate.

`Author` maps to `authors`, `@Id Long id` is generated by PostgreSQL (`GENERATED ALWAYS AS IDENTITY`). With default state detection and no version/Persistable override, a null ID means new (insert); a non-null ID generally means existing (update). `save` is not an arbitrary upsert. IDs generated by an insert can be assigned to the returned entity. Use the returned value rather than assuming the original reference was mutated.

### Why a junction table?

A book can have several authors and an author can have several books. The pair is the identity of the association, not either ID alone.

```mermaid
erDiagram
    AUTHORS ||--o{ AUTHOR_BOOKS : author_id
    BOOKS ||--o{ AUTHOR_BOOKS : logical_book_id
    AUTHORS {
        bigint id PK
        string author_name UK
    }
    AUTHOR_BOOKS {
        bigint author_id PK, FK
        bigint book_id PK
    }
    BOOKS {
        bigint id PK
        string title
    }
```

`BOOKS` is in Bookstore's separate database; the second relationship is logical, not an enforceable database FK. Actual SQL: `PRIMARY KEY (author_id, book_id)` prevents duplicate pairs, `FOREIGN KEY (author_id) REFERENCES authors(id) ON DELETE CASCADE` enforces local author existence and cleans local mappings when an author is deleted. A primary key identifies a row; a foreign key enforces a relationship to another table. No remote Bookstore deletion cascade exists.

```java
@Id
@Embedded.Nullable
AuthorBookId authorBookId;
```

`AuthorBookId` holds `Long authorId` and `Long bookId`. Lombok `@Data` provides equality/hash code for the composite value. Current Spring Data Relational supports combining `@Id` and `@Embedded` for composite IDs; older releases did not have the same support. This is not JPA's `@EmbeddedId` / `@IdClass`. The relational converter flattens embedded properties into columns, using the naming strategy (`authorId` -> `author_id`); no separate ID table or JSON column is created. `@Embedded.Nullable` yields null for an entirely null embedded column set, whereas `@Embedded.Empty` attempts to instantiate the embedded object with null/default values. Primary key columns here are non-null, so that read-time distinction is not practically needed for valid rows.

`ReactiveCrudRepository<AuthorBook, AuthorBookId>` expresses the aggregate type and ID type. A newly created mapping has a non-null composite ID before insert, so default ID-based `save` can treat it as existing. A custom insert avoids that ambiguity and directly handles duplicates. Other legitimate options are explicit template insert or a suitable newness strategy (`Persistable`, version); none was added.

## 8. SQL joins, modifying queries and indexes

```sql
SELECT authors.*
FROM authors
INNER JOIN author_books ON authors.id = author_books.author_id
WHERE author_books.book_id = $1
```

`findAuthorsByBookId(Long bookId)` runs a parameterized native SQL query, not JPQL. One execution can return multiple rows; Spring maps rows to `Author` and exposes `Flux<Author>`. `Flux` preserves the option to stream, map per element and apply demand; `collectList` can be chosen at the HTTP boundary. Returning `Mono<List<Author>>` can also be non-blocking but materializes the list. An empty join cannot distinguish a nonexistent book from an existing book with no mappings.

The composite primary key's B-tree index starts with `author_id`, helping author-to-book lookups. The separate `(book_id, author_id)` index helps book-to-author lookups. Without a leading book column the primary key index is generally less suitable for this predicate (the planner can choose other strategies); an index is not a guarantee of a particular plan. Extra indexes cost storage/write work.

```java
@Modifying
@Query("""
    INSERT INTO author_books (author_id, book_id)
    VALUES (:authorId, :bookId)
    ON CONFLICT (author_id, book_id) DO NOTHING
    """)
Mono<Void> linkBookToAuthor(Long authorId, Long bookId);
```

`@Modifying` marks a DML query, not a row-mapping select. Depending on the method return type it can expose affected rows (numeric), a boolean or only completion (`Void`). Direct modifying SQL bypasses ordinary entity save callbacks/auditing. Named bind parameters and PostgreSQL positional `$1` markers both bind values rather than concatenate SQL. `ON CONFLICT` ignores only the targeted unique conflict; FK errors, connectivity errors and other failures still propagate. `Mono<Void>` does not mean success is guaranteed.

```java
return authorBookRepository.linkBookToAuthor(authorId, bookId)
        .thenReturn(AuthorBookDTO.fromAuthorBook(new AuthorBook(authorBookId)));
```

The DTO contains the known IDs; no readback is necessary to construct it. It is constructed eagerly as an argument, but emitted only on successful completion, including the duplicate/no-op case. The return type does not distinguish a new insertion from an already-present association.

## 9. Concurrency, idempotency and transactions

Idempotency means repeating an operation has the same intended effect as applying it once. The association insert is idempotent for the same valid pair: the PK and `ON CONFLICT` enforce it even with concurrent requests. Author creation is a get-or-create by name, not an atomic upsert:

```mermaid
sequenceDiagram
    participant A as Request A
    participant B as Request B
    participant DB as AuthorDB
    A->>DB: Find name X (empty)
    B->>DB: Find name X (empty)
    A->>DB: Insert X and commit
    B->>DB: Insert X
    DB-->>B: Unique constraint violation
```

The unique author name constraint prevents duplicates, but the losing request can fail. A production get-or-create could use conflict-aware SQL and a readback strategy or carefully recover from the correct constraint violation in a new transaction. A duplicate statement error can abort a PostgreSQL transaction; catching it alone does not restore that transaction. No new implementation is included here.

`@Transactional` on the functional handler create/delete/link methods uses Spring's reactive transaction manager when proxy interception is active. Subscription opens a local transaction; R2DBC operations in the same Reactor Context participate; success commits and eligible failures roll back. It is context-bound rather than ordinary ThreadLocal-bound. A detached subscription may run outside it. Default rollback rules include unchecked exceptions and `Error`, not all checked exceptions; cancellation also triggers rollback in modern Spring reactive transactions. For a response containing a deferred streaming body, transaction scope on the handler Mono need not include the later body subscription. Current transactional writes compose their database operations before returning the response.

Data ownership: AuthorDB owns author details and author-book mapping; Bookstore owns books. `book_id` can be checked only through cooperation with Bookstore or other consistency mechanisms. Neither an R2DBC transaction nor a PostgreSQL FK can make two separate service databases atomic. See the Bookstore README for the end-to-end write workflow and partial failures.

## 10. Review findings — not implemented

- **Functional error contract:** implement explicit functional 404/400 handlers or a common WebExceptionHandler if needed. The existing advice is not an effective fallback for functional endpoints. Map local FK failure to the appropriate HTTP status only after distinguishing its cause; current link endpoint does not explicitly check the author first.
- **Streaming failures:** decide how missing book associations are represented before a stream commits, or establish an in-stream error contract. The batch/stream paths need not behave identically once bytes are sent.
- **Concurrent author creation:** uniqueness is enforced, but the find-then-save race is not recovered. Consider atomic conflict-aware creation. Name matching is case-sensitive under ordinary PostgreSQL comparison; changing normalization is a domain decision.
- **Validation and HTTP semantics:** empty request bodies and nonpositive path IDs are not explicitly handled. `POST /authors` always returns 201 even when an existing row is returned; a 200/201 distinction may better express the contract. `getAllAuthorsStream` is not routed.
- **Data ownership:** the local FK guarantees author existence, not book existence. Seed mappings assume Bookstore book IDs 1–3; if Bookstore reseeds or changes IDs, mappings can become stale. Deleting authors cascades local mappings only.
- **Operational setup:** startup SQL is for learning; `CREATE TABLE IF NOT EXISTS` does not migrate existing schema. SQL initialization modes are `always`, `embedded` and `never`. R2DBC SQL and bind parameters are logged through Spring DatabaseClient and PostgreSQL driver categories, not Hibernate show-sql. Use versioned migrations in production and avoid logging SQL parameter values indiscriminately. Transactional annotations are on handlers here; service-layer boundaries can be easier to reuse, but that would be a design change.

## 11. Official references

- [Reactor reference](https://projectreactor.io/docs/core/release/reference/) and [Mono API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Mono.html) / [Flux API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Flux.html)
- [Reactive Streams specification](https://www.reactive-streams.org/)
- [Java functional interfaces](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/function/package-summary.html)
- [Spring functional WebFlux](https://docs.spring.io/spring-framework/reference/web/webflux-functional.html) and [WebFlux annotated exceptions](https://docs.spring.io/spring-framework/reference/web/webflux/controller/ann-exceptions.html)
- [Jakarta Validation](https://jakarta.ee/specifications/bean-validation/)
- [Spring Data R2DBC mapping](https://docs.spring.io/spring-data/relational/reference/r2dbc/mapping.html), [entity persistence](https://docs.spring.io/spring-data/relational/reference/r2dbc/entity-persistence.html), [query methods](https://docs.spring.io/spring-data/relational/reference/r2dbc/query-methods.html)
- [PostgreSQL constraints](https://www.postgresql.org/docs/current/ddl-constraints.html), [INSERT and ON CONFLICT](https://www.postgresql.org/docs/current/sql-insert.html), [multicolumn indexes](https://www.postgresql.org/docs/current/indexes-multicolumn.html)
- [Spring transaction annotations](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html), [rollback rules](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html)
