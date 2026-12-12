# M20 Bookstore — Learn service communication and reactive error handling

Part 2 of the M20 learning guide. Read the AuthorService guide first if publisher construction, `map`, `flatMap`, `defer` or functional routing are unfamiliar. Here we build on them by following a book creation request across two services. Open the corresponding source file as you work through each step.

**Reading path:** [1. Annotated APIs](#1-start-with-the-book-api) → [2. Persistence](#2-saving-a-book-with-r2dbc) → [3. WebClient](#3-calling-another-service-with-webclient) → [4. Error handling](#4-understanding-reactive-error-handling) → [5. HTTP errors](#5-mapping-http-errors) → [6. Timeouts and retries](#6-what-if-authorservice-is-slow-or-unavailable) → [7. Composition](#7-putting-it-all-together-create-a-book) → [8. Transactions](#8-what-happens-if-linking-fails) → [Revision](#revision-checkpoint).

## 1. Start with the book API

**Open:** `controller/BookController.java`.

```java
@PostMapping
Mono<ResponseEntity<BookDTO>> createBook(@RequestBody @Valid BookDTO bookRequest) {
    return bookService.createBook(bookRequest)
            .map(bookDTO -> ResponseEntity.status(HttpStatus.CREATED).body(bookDTO));
}
```

Unlike AuthorService, this service uses the annotated WebFlux programming model. Spring discovers the route from annotations, decodes the JSON body and validates it before invoking this controller method. `bookService.createBook` returns a `Mono<BookDTO>`; `map` converts the emitted DTO into a `ResponseEntity<BookDTO>` (status, headers and body). No inner publisher is returned by `ResponseEntity.status(...).body(...)`, so `map` is sufficient.

```text
JSON -> Jackson -> BookDTO -> @Valid -> Controller -> Service
                                  |                      |
                           Invalid request          Business rules
                                  |                      |
                       WebExchangeBindException    Mono.error(...)
                                  +----------+-----------+
                                       Controller advice
```

`@NotBlank`, `@Null`, `@Size` and price constraints in `BookDTO` validate the input. Checking whether a title already exists is business validation: it requires a database query. For the shown DTO parameter, `WebExchangeBindException` is the WebFlux validation exception; `MethodArgumentNotValidException` is commonly associated with Spring MVC. Other WebFlux method-validation or decoding failures can use different exceptions.

Compare the read endpoints: `/books` collects `Flux<BookDTO>` to a list and returns JSON; `/books/stream` returns the Flux as `text/event-stream` with a one-second delay between elements (a learning demonstration, not a requirement for streaming). A Flux does not automatically mean SSE: the HTTP media type determines how the response is written.

## 2. Saving a book with R2DBC

**Open:** `entity/Book.java`, `repository/BookRepository.java`, `application.yaml`, `schema.sql`.

R2DBC allows relational database operations to participate in a non-blocking pipeline, unlike ordinary JDBC. Spring Data R2DBC is not JPA: no Hibernate persistence context, automatic dirty checking or lazy-loaded relationships.

The repository uses both derived queries (`existsByTitle`) and parameterized SQL (`findAllByAuthor`, `findBooksInPriceRange`). A `Flux<Book>` can emit multiple rows; `Mono<Boolean>` represents a single existence result. `Book.fromBookDTO` intentionally creates an entity without an ID so `save` recognizes it as new and PostgreSQL generates its identity. Use the returned saved book to obtain its generated ID.

`@CreatedDate`, `@LastModifiedDate` and `@EnableR2dbcAuditing` populate timestamps through application-side entity callbacks. SQL defaults such as `DEFAULT CURRENT_TIMESTAMP` are a separate database mechanism; a default is used when the column is omitted or explicitly set to `DEFAULT`, not whenever a supplied value is null. A default alone also does not automatically update a timestamp on every update.

### Why have a connection pool if I/O is non-blocking?

Non-blocking threads and database connections are different resources. A request can release the event-loop thread while it waits for a database response, but the operation may still occupy a connection.

```text
Many HTTP requests -> few event-loop threads -> R2DBC pool -> PostgreSQL
                                               max 20 connections
                                                  |
                                      additional requests wait for one
```

This service configures 5 initial connections, 20 maximum, 30-minute idle limit, 5-second acquisition timeout, and a `SELECT 1` validation query. Acquisition timeout concerns obtaining a connection, not executing a SQL query. More threads (including virtual threads) do not create more database capacity. Virtual threads can make blocking waits cheaper; they do not make JDBC a Reactive Streams API.

The schema currently drops and recreates the books table at initialization. This is convenient for learning but not durable production migration practice, particularly because AuthorService retains its mappings.

## 3. Calling another service with WebClient

**Open:** `client/WebClientConfig.java`, `service/AuthorService.java` (the Bookstore HTTP client wrapper, not the remote service class).

Bookstore owns books; AuthorService owns authors and their associations. They communicate through HTTP instead of directly reading each other's database.

```java
authorWebClient.post()
        .uri("")
        .bodyValue(authorDTO)
        .retrieve()
        .bodyToMono(AuthorDTO.class);
```

The base URL is `http://localhost:9090/authors`. Read the chain as the construction of a POST operation. `bodyValue` supplies the request DTO; `retrieve` configures response extraction; `bodyToMono` describes decoding the response into an `AuthorDTO`. With this cold exchange, the HTTP request is triggered when the result publisher is subscribed to.

```mermaid
sequenceDiagram
    participant B as Bookstore pipeline
    participant W as WebClient / Reactor Netty
    participant A as AuthorService
    B->>W: Subscribe to response Mono
    W->>W: Acquire or establish connection
    W->>A: POST /authors, JSON body
    A-->>W: HTTP status, headers, JSON body
    W->>W: Status handling and body decoding
    W-->>B: AuthorDTO or error signal
```

| Header | Meaning |
|---|---|
| `Content-Type: application/json` | Format of the request body |
| `Accept: application/json` | Preferred response format |

Both are configured as default headers. They are not the same thing. The server may reject an unsupported request format or may be unable to produce the requested response format. WebClient codecs perform JSON serialization and deserialization. `bodyToFlux(AuthorDTO.class)` can decode a JSON array as individual elements; `toBodilessEntity()` obtains status and headers without retaining a body. The latter followed by `then()` gives `Mono<Void>` in the link method.

## 4. Understanding reactive error handling

This is the foundation for understanding the rest of the client code. Imagine that a repository or HTTP request fails. Its publisher sends an `onError` signal downstream; it does not emit an ordinary value. Consequently `map` and `flatMap` callbacks that need a value are skipped.

### 4.1 Why does the generic signature look complicated?

A Java function accepts one value and returns another:

```java
@FunctionalInterface
interface Function<T, R> {
    R apply(T t);
}
```

The relevant Reactor signatures (untyped overloads) are:

```java
// Mono<T>
Mono<T> onErrorMap(Function<? super Throwable, ? extends Throwable> mapper);
Mono<T> onErrorResume(Function<? super Throwable, ? extends Mono<? extends T>> fallback);

// Flux<T>
Flux<T> onErrorResume(Function<? super Throwable, ? extends Publisher<? extends T>> fallback);
```

Read the Flux fallback type from the outside in:

```text
Function< ? super Throwable, ? extends Publisher<? extends T> >
          input              output
          accepts an error   returns a compatible publisher of T values
```

`? super Throwable` allows a function accepting `Throwable` or a supertype. `? extends T` allows values of T or a subtype. Mono's overload specifically requires a Mono, while Flux can accept a compatible Publisher. Class-based overloads let us handle specific exception types; their callback receives that type.

Other interfaces encountered in this project: `Predicate<T>.test(T)` returns a boolean (retry filter), `Consumer<T>.accept(T)` returns void (logging), and `BiFunction<T,U,R>.apply(T,U)` returns R (retry exhaustion factory).

### 4.2 Transforming an error is not recovering from it

| Operator | Callback result | What happens next? |
|---|---|---|
| `doOnError` | Nothing (`void`) | Observes the error; normally propagates it |
| `onErrorMap` | Throwable | Propagates a transformed error |
| `onErrorResume` | Publisher | Subscribes to an alternative sequence |
| `onErrorReturn` | Fallback value (argument) | Emits the value and completes |
| `switchIfEmpty` | Alternative publisher (argument) | Only handles empty successful completion |

`Mono.error(ex)` creates a failing publisher. `Mono.just(ex)` creates a publisher that emits the exception as a normal value. This distinction becomes important with WebClient's `onStatus` contract below.

### 4.3 Will only the nearest error handler execute?

**No.** Unlike mutually exclusive Java catch clauses, reactive operators form a chain. Each operator examines the signal received from its immediate upstream. Consider this illustrative example (not added to the service):

```java
Mono.<String>error(new IllegalArgumentException("Invalid request"))
        .doOnError(IllegalArgumentException.class, ex -> log.info("Observed"))
        .onErrorMap(IllegalArgumentException.class,
                ex -> new IllegalStateException("Mapped", ex))
        .onErrorResume(IllegalStateException.class,
                ex -> Mono.just("fallback"))
        .map(String::toUpperCase);
```

```text
IllegalArgumentException
        | doOnError          logs Observed; same error continues
        | onErrorMap         replaces it with IllegalStateException
IllegalStateException
        | onErrorResume      subscribes to Mono.just("fallback")
"fallback"
        | map                ordinary value processing resumes
"FALLBACK" -> complete
```

All three error operators run here. If a later handler matched only `IllegalArgumentException`, it would skip the transformed `IllegalStateException`. Once a handler successfully recovers, later error handlers have no error to handle, unless the fallback or subsequent processing fails. An earlier operator cannot catch an error produced downstream of it. Recovery does not restart the failed source from its last statement.

### 4.4 Why can't I use a normal try-catch?

```java
// Illustrative: only synchronous exceptions during assembly are caught here.
try {
    return authorWebClient.get().uri("/1").retrieve().bodyToMono(AuthorDTO.class);
} catch (RuntimeException ex) {
    return Mono.error(ex);
}
```

When this method returns the Mono, the Java stack frame containing `try` is gone. The request can fail later during subscription. That error is delivered as a signal, not thrown back into the earlier stack frame. A `try-catch` around `subscribe()` is not a substitute either. Handle errors within the pipeline. A local `try-catch` can still be useful for genuinely synchronous work inside a callback.

## 5. Mapping HTTP errors

**Open:** `WebClientConfig.java`, `service/AuthorService.java`, `error/GlobalExceptionHandler.java`.

There are two different layers: the remote service returns an HTTP status; our client converts that response into a reactive error; our controller advice converts a resulting exception into an HTTP response for the original caller.

```text
AuthorService HTTP 404 -> WebClient status handler -> domain exception
      -> Bookstore error signal -> controller advice -> Bookstore HTTP response
```

`retrieve()` already turns 4xx and 5xx statuses into `WebClientResponseException` by default. `onStatus` customizes the mapping; it is not required simply to make a failure propagate. The exact callback contract is:

```java
ResponseSpec onStatus(
        Predicate<HttpStatusCode> statusPredicate,
        Function<ClientResponse, Mono<? extends Throwable>> exceptionFunction);
```

Notice that it expects a Mono containing a Throwable **as its value**. The WebClient infrastructure then propagates that Throwable as an error. Returning `Mono.empty()` from a matching status handler suppresses that status's error treatment.

From `linkBookToAuthor` (excerpt):

```java
.onStatus(HttpStatusCode::is4xxClientError, response -> {
    if (response.statusCode().value() == 404)
        return Mono.just(new ResourceNotFoundException("Author", authorId.toString()));

    return response.bodyToMono(ApiError.class)
            .map(apiError -> new IllegalArgumentException(apiError.message()))
            .switchIfEmpty(Mono.fromSupplier(() ->
                    new IllegalArgumentException("Invalid author-book mapping request")));
})
```

The 404 case produces a domain exception; other 4xx cases try to decode the error body. The empty-body fallback ensures a Throwable is still supplied; malformed JSON is a separate decoding failure. `defaultStatusHandler` in the configuration handles 5xx by logging and using `response.createException()`. Request-specific `onStatus` handlers have priority over default handlers; this selection is distinct from a chain of Reactor error operators.

The two main client exception families are:

- `WebClientResponseException`: an HTTP error response was received (default status mapping).
- `WebClientRequestException`: the request/exchange failed at the transport level, for example a connection failure.

The Bookstore `@RestControllerAdvice` maps `ResourceNotFoundException` to 404, `IllegalArgumentException` and DTO validation errors to 400, and `WebClientRequestException` to 503. Specific exception matches are generally preferred within an advice. Reactor timeout and retry-exhaustion errors are not necessarily `WebClientRequestException`; the current advice does not explicitly map them. The AuthorService functional router does not reliably supply every 404 or error-body format assumed by this client. These are existing contract limitations, not required framework behaviour.

## 6. What if AuthorService is slow or unavailable?

**Open:** `service/AuthorService.java` → `createAuthor`.

First distinguish three timeouts:

```text
Acquire connection -> establish TCP -> send HTTP -> receive response -> decode DTO
                      |                           |
                connect timeout              response timeout
|------------------- Reactor Mono.timeout (for this pipeline) ------------------|
```

| Timeout | What it limits |
|---|---|
| Connection timeout | Establishing a new TCP connection (not pool acquisition) |
| Reactor Netty response timeout | Maximum interval between network reads while receiving an HTTP response |
| Reactor `Mono.timeout` | Time until the upstream Mono produces its result or terminates |

The WebClient configuration does not explicitly set transport connection or response timeouts. Only `createAuthor` has the two-second Reactor timeout; linking and author lookup do not have that same policy.

### How the retry is configured

```java
.timeout(Duration.ofSeconds(2))
.retryWhen(Retry.backoff(2, Duration.ofMillis(300))
        .filter(ex -> ex instanceof TimeoutException)
        .doBeforeRetry(signal ->
                log.info("Retry attempt {} for Author: {}",
                        signal.totalRetries() + 1, authorDTO))
        .onRetryExhaustedThrow((spec, signal) ->
                new RuntimeException(
                        "Author Service Down after max retries of 2",
                        signal.failure())))
```

1. An attempt that does not emit in two seconds fails with Reactor's `java.util.concurrent.TimeoutException`.
2. The filter permits that exception to trigger a retry. It does not retry every network or HTTP error.
3. Retry waits according to exponential backoff and resubscribes upstream, making another request. Jitter introduces randomness to avoid many clients retrying simultaneously.
4. `2` means two retries **after** the initial attempt (three attempts maximum). `totalRetries()` starts at zero before the first retry. Once exhausted, our callback produces a runtime exception with the original failure as its cause.

```text
Approximate all-timeout timeline (ignoring jitter and scheduling overhead)
Attempt 1 |-- 2s --|  wait ~300ms
Attempt 2          |-- 2s --|  wait ~600ms
Attempt 3                   |-- 2s --| -> exhaustion
```

Reactor's backoff uses jitter by default; the first delay is constrained by the configured minimum. Exact delays are not fixed. `doBeforeRetry` observes retry signals; the separate `doOnError(WebClientResponseException.class, ...)` after retry logs matching final HTTP failures, not every failed attempt.

**Operator order matters:** `source.timeout(2s).retryWhen(...)` times each attempt independently, whereas `source.retryWhen(...).timeout(2s)` imposes a timeout on the overall retrying Mono. Neither guarantees the remote operation did not commit. Cancellation may stop waiting locally while the server continues its work. Retrying a POST therefore requires careful idempotency design, not just a retry policy.

## 7. Putting it all together: create a book

**Open:** `service/BookService.java` → `createBook`.

We need the author's ID from AuthorService and the generated book ID from the local database before linking them. Follow each publisher type:

```text
existsByTitle(title)          Mono<Boolean>
      | flatMap
createAuthor(...)             Mono<AuthorDTO>
      | flatMap
bookRepository.save(...)      Mono<Book>
      | nested flatMap (both IDs now available)
linkBookToAuthor(...)         Mono<Void>
      | thenReturn(book)
                              Mono<Book>
      | map(BookDTO::fromBook)
                              Mono<BookDTO>
```

If the title exists, the first `flatMap` returns `Mono.error(new IllegalArgumentException(...))` instead of calling AuthorService. If it does not, execution progresses through the stages. Nesting the callbacks makes both `authorDTO` and `book` available when needed.

```java
return bookRepository.save(Book.fromBookDTO(bookRequest))
        .flatMap(book -> {
            return authorService.linkBookToAuthor(authorDTO.id(), book.getId())
                    .thenReturn(book);
        });
```

Why not `map` after linking? Its return type is `Mono<Void>`, which emits no value. `thenReturn(book)` waits for successful completion and emits the known book. It will not emit if linking fails. We do not subscribe manually; the entire chain stays connected to the controller response.

## 8. What happens if linking fails?

**Open:** `@Transactional` on `BookService.createBook`.

Spring wraps the returned publisher in a transaction through a proxy. For a reactive R2DBC transaction, subscription begins the transaction and Reactor Context carries the transaction-bound resources (rather than just a thread-local connection). Operations participating in that transaction use those resources. Successful completion commits; a rollback-eligible failure rolls back. Independent subscriptions or proxy-bypassing self-invocation can break these assumptions.

```mermaid
sequenceDiagram
    participant B as Bookstore
    participant BD as BookstoreDB
    participant A as AuthorService
    participant AD as AuthorDB
    B->>BD: Begin local transaction; check title
    B->>A: Create or retrieve author
    A->>AD: Find or insert author, commit locally
    A-->>B: Author ID
    B->>BD: Insert book, obtain ID (uncommitted)
    B->>A: Link author ID and book ID
    A->>AD: Insert association, commit locally
    A-->>B: Success
    B->>BD: Commit local transaction
```

This is the successful path, assuming the transaction proxy and reactive transaction manager are active. `@Transactional` in Bookstore does not span both databases.

| Failure | What may remain? |
|---|---|
| Author creation succeeds, book insert fails | Author remains in AuthorDB |
| Book insert succeeds, linking fails | Bookstore may roll back; remote outcome may be uncertain |
| Link commits remotely, local commit fails | Association can reference a missing book |

### The checked exception detail

`ResourceNotFoundException extends Exception` is checked. Spring's usual rollback rule covers `RuntimeException` and `Error`, not every checked exception. Even though `Mono.error(checkedException)` propagates the failure, it does not automatically make it rollback-eligible. If a mapped 404 occurs after the book insert, the local transaction may commit and still propagate the error. A configured rollback rule such as `rollbackFor = ResourceNotFoundException.class` or an unchecked domain exception would change that, but neither has been implemented. Do not recover a failure inside a transaction unless a successful commit after recovery is intended.

**Is explicit error mapping while linking necessary?** No for basic failure propagation, yes if you want that particular domain exception mapping. Do not remove propagation or swallow the failure. The default status handler also produces an error for unsuccessful HTTP 4xx/5xx responses. Changing rollback or API semantics requires a separate decision.

### Why the title existence check is insufficient

```text
Request A: exists(title) -> false ---- INSERT title -> succeeds
Request B: exists(title) -> false ---- INSERT title -> can also succeed
```

The books table has no unique title constraint; two requests can both pass the pre-check. A database constraint is needed if title uniqueness is truly the business rule. AuthorService's link table does enforce a unique pair with `ON CONFLICT DO NOTHING` (see Part 1), but that does not make the full create-book workflow idempotent.

A local rollback cannot undo remote writes. A real distributed system needs explicit ownership, idempotency and failure-recovery decisions. Here Bookstore keeps an author name in addition to the remote relationship, with no automatic synchronization. Holding a local DB transaction open during HTTP calls can also occupy a pooled connection for longer. Compensation or asynchronous coordination could be explored in later learning modules, not added here.

## Revision checkpoint

Trace one create request in the code and answer:

- Why do we use `map` to build a `ResponseEntity` but `flatMap` to invoke a repository or WebClient method?
- Does an `onErrorMap` stop a later `onErrorResume` from running? When can several error handlers execute?
- Why does WebClient `onStatus` return `Mono.just(exception)` while a service often returns `Mono.error(exception)`?
- With two retries, how many requests are possible? What is the effect of placing `timeout` before versus after retry?
- If the remote link fails, will `thenReturn` emit the book? Will the local transaction always roll back? Can it undo a remote commit?

**Review notes, not implemented changes:** align remote status/body contracts and rollback rules; decide uniqueness/idempotency requirements; set appropriate timeout policies; avoid destructive schema initialization with persistent remote mappings; avoid logging sensitive full HTTP bodies or SQL parameters in production. Other current limitations: author lookups do not verify local book existence; price range ordering is not validated; `doOnSuccess` can receive null on empty completion; DTO constraints differ between services. Consider exact decimal money types, externalized configuration and standard application logging later.

### References for deeper reading

[Reactor error handling](https://projectreactor.io/docs/core/release/reference/coreFeatures/error-handling.html) · [Mono API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Mono.html) · [Flux API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Flux.html) · [WebClient retrieve](https://docs.spring.io/spring-framework/reference/web/webflux-webclient/client-retrieve.html) · [Reactor Netty HTTP client](https://projectreactor.io/docs/netty/release/reference/http-client.html) · [RetryBackoffSpec](https://projectreactor.io/docs/core/release/api/reactor/util/retry/RetryBackoffSpec.html) · [Spring transaction rollback rules](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html) · [WebFlux validation](https://docs.spring.io/spring-framework/reference/web/webflux/controller/ann-validation.html)
