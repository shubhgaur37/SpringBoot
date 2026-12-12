# Bookstore — Reactive composition, WebClient and distributed systems

A progressive reference built around the existing Bookstore implementation. For detailed functional routing, explicit validation, composite keys and junction-table SQL, see the companion AuthorService `learnings/README.md`. This guide focuses on annotated WebFlux, reactive persistence, HTTP clients and cross-service workflows. Examples marked illustrative are not changes to the application.

## Contents

1. [Reactive fundamentals and composition](#1-reactive-fundamentals-and-composition)
2. [Annotated WebFlux and validation](#2-annotated-webflux-and-validation)
3. [R2DBC mapping, schema and auditing](#3-r2dbc-mapping-schema-and-auditing)
4. [WebClient and the HTTP lifecycle](#4-webclient-and-the-http-lifecycle)
5. [Reactive error handling](#5-reactive-error-handling)
6. [HTTP error mapping and global handlers](#6-http-error-mapping-and-global-handlers)
7. [Timeouts and retries](#7-timeouts-and-retries)
8. [Creating a book across two services](#8-creating-a-book-across-two-services)
9. [Transactions, concurrency and consistency](#9-transactions-concurrency-and-consistency)
10. [Review findings — not implemented](#10-review-findings--not-implemented)
11. [Official references](#11-official-references)

## 1. Reactive fundamentals and composition

Reactor publishers describe work and the signals produced by that work. `Mono<T>` emits zero or one value; `Flux<T>` emits zero or more; `Mono<Void>` emits no value but can complete or fail. `onNext` carries a non-null value, `onComplete` means successful termination, and `onError` means failed termination. A subscriber requests demand (backpressure) and may cancel. Operators may adjust demand and buffer data. Non-blocking does not imply a separate thread for every operator.

```mermaid
flowchart LR
    A[Assemble publisher chain] --> B[Return publisher to WebFlux]
    B --> C[WebFlux subscribes]
    C --> D[Cold R2DBC or HTTP source executes]
    D --> E[Values / completion / error]
    E --> F[Operators and response writer]
```

Java arguments and ordinary method calls execute at assembly time; many I/O publishers are cold, meaning each subscription initiates the described I/O. Operators run as signals arrive. No explicit `subscribe()` or `block()` is needed in service methods. Spring handles the endpoint subscription; operators such as `flatMap`, `switchIfEmpty` and `then` manage their inner publishers. Manual detached subscriptions can break error propagation and transaction context. Blocking code on an event-loop thread is still blocking, even when wrapped in a Mono.

```java
return bookRepository.findById(id)
        .switchIfEmpty(Mono.error(
                new ResourceNotFoundException("Book", id.toString())))
        .map(BookDTO::fromBook);
```

`findById` returns `Mono<Book>`. Missing row means empty completion; `switchIfEmpty` subscribes to the fallback `Mono.error`, turning absence into failure. A real database failure bypasses this fallback. `map` converts the emitted entity to `BookDTO` but is skipped on error. The exception is constructed when this expression is assembled, not necessarily when it is needed. `Mono.error(() -> ...)` can defer its creation.

| Operator | When it runs | Example result |
| --- | --- | --- |
| `map(T -> R)` | A value arrives | `Mono<Book>` -> `Mono<BookDTO>` |
| `flatMap(T -> Mono<R>)` | A value arrives, then composes inner publisher | `Mono<Boolean>` -> `Mono<AuthorDTO>` |
| `switchIfEmpty` | Source completes without a value | Empty -> fallback value or error |
| `then()` | Source successfully completes | `Mono<Void>` |
| `thenReturn(value)` | Source successfully completes | `Mono<Book>` even if previous source emitted no value |
| `collectList()` | Flux completes | `Mono<List<T>>` |

```
map(book -> BookDTO.fromBook(book))          -> Mono<BookDTO>
map(id -> authorClient.getAuthor(id))        -> Mono<Mono<AuthorDTO>> (illustrative)
flatMap(id -> authorClient.getAuthor(id))    -> Mono<AuthorDTO> (illustrative)
```

`flatMap` calls the mapper and subscribes to its returned publisher when a value arrives. It flattens the nested result without blocking. `Mono.flatMap` expects a Mono; `flatMapMany` can compose a multi-value publisher. `Flux.flatMap` can merge concurrent inner publishers, so result order is not necessarily preserved. `thenReturn` ignores the preceding value and depends on completion rather than an `onNext` signal.

Lazy creation: `Mono.just(value)` evaluates its argument immediately; `Mono.fromSupplier(() -> value)` computes at subscription; `Mono.defer(() -> publisher)` constructs a publisher at subscription. AuthorService uses `switchIfEmpty(Mono.defer(() -> authorRepository.save(...)))` to avoid constructing the new entity and save publisher until needed. The non-deferred cold save would still wait for subscription to execute SQL. See AuthorService's diagram and examples.

## 2. Annotated WebFlux and validation

Bookstore uses `@RestController` and `@RequestMapping("/books")`. Spring chooses a method, resolves its parameters, decodes the body using codecs, validates arguments where applicable, invokes the method, subscribes to its result, and serializes the response. A DTO is a data transfer object; it represents the HTTP contract separately from the persistence entity.

| Route | Behaviour |
| --- | --- |
| `GET /books` (optional `author`) | JSON list of all books or exact author match |
| `GET /books?min=...&max=...` | Price range, inclusive SQL `BETWEEN` |
| `GET /books/stream` (optional `author`) | Server-sent events (SSE) |
| `GET /books/{bookId}` | A book, or not-found error |
| `POST /books` | Create book, 201 on success |
| `GET /books/{bookId}/authors` | Author list from AuthorService |

`@GetMapping(params = {"min", "max"})` constrains **which method is selected**; `@RequestParam` binds values to method arguments. `@PathVariable` binds path segments. Neither annotation itself validates business meaning such as `min <= max`.

```java
return bookService.getAllBooks(author)
        .collectList().map(ResponseEntity::ok);
```

The service returns `Flux<BookDTO>`; `collectList` yields one list; `map` yields `Mono<ResponseEntity<List<BookDTO>>>`. A response entity carries the HTTP status, headers and body. With the stream endpoint the Flux itself is returned and `produces = MediaType.TEXT_EVENT_STREAM_VALUE` selects SSE. `delayElements(Duration.ofMillis(1000))` demonstrates paced delivery rather than blocking sleeps. A batch buffers its elements before sending the response; an SSE stream sends events incrementally, subject to transport buffering. Once a response is committed, an error cannot replace its status with a new HTTP error response.

### Request validation

```java
Mono<ResponseEntity<BookDTO>> createBook(@RequestBody @Valid BookDTO bookRequest)
```

`@RequestBody` decodes JSON to `BookDTO`, while `@Valid` invokes Jakarta Bean Validation. `@Null` rejects a supplied ID, `@NotBlank` rejects missing or blank title/author, `@Size` constrains title length, `@NotNull` requires price, and decimal limits constrain its range. `@DecimalMin` and `@DecimalMax` do not portably guarantee validation for floating-point types; consider `BigDecimal` if exact decimal semantics matter. Request validation is different from business validation, such as checking a duplicate book title.

| Model | Typical body validation error |
| --- | --- |
| Spring MVC annotated controller | `MethodArgumentNotValidException` |
| Spring WebFlux annotated controller | `WebExchangeBindException` |
| Method-level constraints in modern WebFlux | `HandlerMethodValidationException` can apply |
| Functional AuthorService | Explicit validator returns `Mono.error(ValidationException)` |

Malformed JSON or argument conversion errors are different from constraint violations; Jakarta `ConstraintViolationException` and other validation exceptions can appear depending on the integration. In `GlobalExceptionHandler`, `ex.getFieldErrors().stream().map(...).toList()` converts field errors into `SubError(fieldName, error)`. This Java Stream processes a collection synchronously; it is not reactive backpressure or network streaming. Object-level errors are not included by `getFieldErrors()`.

## 3. R2DBC mapping, schema and auditing

### R2DBC versus JPA/JDBC

| JPA / JDBC | Spring Data R2DBC |
| --- | --- |
| JDBC I/O ordinarily blocks the caller | Reactive relational driver exposes non-blocking publishers |
| ORM may track entities in a persistence context | Explicit persistence operations; no JPA dirty checking |
| JPA provider may support schema generation, proxies, relationship cascades | SQL schema/migrations and explicit relational mapping; no JPA `ddl-auto` |

`BookRepository extends ReactiveCrudRepository<Book, Long>` offers derived methods such as `existsByTitle`. `@Query` overrides derived SQL with native database SQL (not JPQL). For instance `SELECT * FROM "Books" WHERE author = $1` uses a parameter placeholder and a quoted, case-sensitive PostgreSQL table name. `findBooksInPriceRange` returns a Flux from one query that may yield many rows. The parameter names in the Java API do not replace bound values or concatenate SQL.

The `@Table` annotation maps the entity to its SQL table, `@Id` identifies the primary key, and Spring Data maps other persistent properties even without annotations. The default naming convention converts `createdAt` into `created_at`; `@Column` can override the name and coexist with auditing annotations. Field/property access and constructor materialization are separate from naming strategy; Spring Data can use generated accessors, reflection and constructors/setters depending on the model. Lombok provides the Java builder and accessors; it is not the persistence engine.

### Identity and newness

`Book.fromBookDTO` builds a Book without an ID or timestamps. With default ID-based state detection (no version or `Persistable` override), a null `Long` ID is new, so `save` inserts; a non-null ID is typically treated as existing, so `save` updates. PostgreSQL `GENERATED ALWAYS AS IDENTITY` creates the ID. Spring Data can retrieve generated IDs and populate the returned entity; this is not a guarantee of a complete row reload. Explicit insert/update, versioning and `Persistable.isNew` can change how newness is managed. Never rely on `save` as a general upsert.

### Schema initialization and migrations

`application.yaml` configures R2DBC, pooling and SQL init. Bookstore `schema.sql` drops and recreates `"Books"`; `data.sql` inserts three demo books. `spring.sql.init.mode: always` enables startup initialization. A `CREATE TABLE IF NOT EXISTS` statement alone does not add new columns to an existing table. An illustrative migration would be `ALTER TABLE "Books" ADD COLUMN quantity INTEGER;` (not implemented). Production uses versioned migrations rather than dropping data. R2DBC runtime access and a migration tool's JDBC connection can be configured separately. Current pool settings: 5 initial, 20 maximum connections, 30-minute max idle, 5-second acquire limit, `SELECT 1` validation. These are database pool settings, not WebClient HTTP timeouts.

### Connection pooling versus thread utilization

A connection pool reuses authenticated database connections, avoids repeated connection establishment and limits database resource consumption. Idle connections become eligible for eviction after the configured idle interval. The acquisition deadline limits waiting for a connection, **not SQL execution time**. The validation query checks a connection before it is handed out, subject to pool configuration. Spring Boot SQL initialization modes are `always`, `embedded` and `never`. R2DBC has no Hibernate `show-sql` setting; the configured Spring DatabaseClient and PostgreSQL driver loggers expose SQL, and the parameter logger may expose bound values.

Consider 100 concurrent requests and a maximum of 20 connections, each held for 500 ms. Under ideal conditions (one operation per request, uniform durations, no extra overhead or timeouts):

```
0–0.5s    : requests  1–20
0.5–1.0s  : requests 21–40
1.0–1.5s  : requests 41–60
1.5–2.0s  : requests 61–80
2.0–2.5s  : requests 81–100
```

Idealized throughput is 20 / 0.5 = 40 operations per second and total time is about 2.5 seconds. Both JDBC and R2DBC face the same connection bottleneck. Reactive programming does not intrinsically make SQL faster.

| Model | When 20 connections are occupied |
| --- | --- |
| JDBC + platform threads | Remaining requests may block threads waiting for connections or I/O. |
| R2DBC | Pending acquisitions and I/O are represented by publishers; no dedicated thread has to wait for each request. |
| JDBC + virtual threads | Supported blocking operations may unmount virtual threads from carrier threads; connection limits still apply. |

Thread pools manage execution threads; connection pools manage database connections. Even 10,000 concurrent HTTP requests cannot acquire more than 20 database connections simultaneously from this pool. Actual throughput depends on database capacity, query and transaction duration, and acquisition limits. See [R2DBC Pool](https://github.com/r2dbc/r2dbc-pool) and [Java virtual threads](https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html).

### Application-level auditing versus database defaults

```java
@EnableR2dbcAuditing // application configuration
```

```java
@CreatedDate
LocalDateTime createdAt;

@LastModifiedDate
LocalDateTime updatedAt;
```

Annotations alone do not enable auditing. Spring Data's auditing callback runs before entity conversion; it fills creation and last modification metadata using the application clock (by default modification can also be populated on creation). On ordinary saves, persistent property values become bound SQL columns. Direct custom modifying queries can bypass entity callbacks. On insert, database identity generates the ID, but arbitrary database defaults (e.g. timestamps) are not automatically hydrated by every save operation.

```mermaid
flowchart TD
    A[BookDTO] --> B[Book with null ID and timestamps]
    B --> C[save: detect new entity]
    C --> D[Auditing callback sets dates]
    D --> E[Relational converter maps properties to columns]
    E --> F[PostgreSQL INSERT generates ID]
    F --> G[Saved entity with ID and application dates]
    G --> H[BookDTO.fromBook copies dates]
```

Both timestamp columns in the schema have `DEFAULT CURRENT_TIMESTAMP`. A database default applies when a column is omitted or `DEFAULT` is requested, not when a non-null application value is explicitly supplied (or when SQL sends explicit null). It does not automatically refresh `updated_at` on updates; an explicit update/trigger is needed for database-managed modification dates. Defaults can help other SQL writers, including seed inserts, but dual clocks may differ. Application-generated `LocalDateTime` has no offset; for cross-region systems, decide on UTC/`Instant` and database timestamp semantics. Database-generated arbitrary values can be retrieved using explicit `RETURNING`/reload strategies if required. `BookDTO.fromBook` copies both dates from the persisted entity; it does not fetch them itself.

## 4. WebClient and the HTTP lifecycle

`service.AuthorService` in Bookstore is an HTTP client adapter, not the remote author business service. `WebClientConfig` builds one reusable bean at base URL `http://localhost:9090/authors`. A WebClient uses codecs and a reactive HTTP connector (Reactor Netty in the usual WebFlux setup); it does not use the R2DBC pool.

```mermaid
sequenceDiagram
    participant B as Bookstore service
    participant W as WebClient and HTTP connector
    participant A as AuthorService
    participant D as AuthorDB
    B->>W: Assemble post / uri / bodyValue / retrieve / bodyToMono
    Note over B,W: No HTTP exchange yet for the cold publisher
    B->>W: Subscription through composed pipeline
    W->>A: HTTP request with JSON body
    A->>D: Reactive database operations
    D-->>A: Data or error
    A-->>W: HTTP status, headers, body
    W-->>B: Decoded DTO or onError
```

`post()` selects the method; `uri("")` uses the base endpoint, URI templates substitute IDs; `bodyValue(authorDTO)` supplies the Java value to encode; `retrieve()` creates a response specification; `bodyToMono(AuthorDTO.class)` extracts one decoded response, `bodyToFlux(AuthorDTO.class)` extracts a sequence (e.g. a JSON array of authors). A response body must be consumed or released so transport resources can be managed. `toBodilessEntity()` consumes/releases the body and exposes status/headers in a `Mono<ResponseEntity<Void>>`; `then()` discards that entity.

| Header | Meaning |
| --- | --- |
| `Content-Type: application/json` | Format of a request body (or response body when on response) |
| `Accept: application/json` | Client prefers a JSON response |

The bean sets both as default headers. A GET need not have a body or Content-Type, and Accept is not a guarantee that the server responds in that format. The remote batch authors route returns JSON and its `/stream` sibling explicitly selects SSE. `retrieve()` is convenient for normal body decoding/status handling; `exchangeToMono`/`exchangeToFlux` are useful when status-dependent response decoding is needed and require careful response-body handling. All are reactive APIs; actual I/O depends on the connector.

## 5. Reactive error handling

### Java functional interfaces and exact operator contracts

```java
@FunctionalInterface
interface Function<T, R> {
    R apply(T t);
}
```

A lambda is an implementation of a functional interface (one abstract method). `T` is the input type; `R` is the returned type. `Predicate<T>` returns boolean from `test(T t)`; `Consumer<T>` returns void from `accept(T t)`; `Supplier<T>` returns T from `get()`; `BiFunction<T,U,R>` returns R from `apply(T t,U u)`.

The wildcard `? super Throwable` allows a function accepting Throwable or a supertype (such as Object); `? extends Throwable` permits a subtype as its result. `? extends T` permits a publisher of a subtype of the pipeline's element type.

```java
// Mono<T> API (untyped overloads)
Mono<T> onErrorMap(Function<? super Throwable, ? extends Throwable> mapper);
Mono<T> onErrorResume(Function<? super Throwable, ? extends Mono<? extends T>> fallback);

// Flux<T> API (untyped overloads)
Flux<T> onErrorResume(Function<? super Throwable, ? extends Publisher<? extends T>> fallback);
```

The general learning signature `Function<? super Throwable, ? extends Publisher<? extends T>>` describes a function that takes an error and returns a compatible reactive publisher. That is the Flux overload; Mono specifically requires a compatible Mono. Both also have overloads for matching exception classes or predicates. The class-based overload supplies the matching subtype to the callback.

| Operator | Callback | Effect |
| --- | --- | --- |
| `doOnError` | Consumer | Observe/log; error continues if callback succeeds |
| `onErrorMap` | Function from Throwable to Throwable | Change exception type/message; still failure |
| `onErrorResume` | Function from Throwable to publisher | Subscribe to replacement publisher; may recover |
| `onErrorReturn` | Constant fallback value | Recover with value |
| `switchIfEmpty` | Alternate publisher | React only to empty completion, not failure |

`Mono.error(ex)` signals failure; `Mono.just(ex)` emits ex as data. An API can explicitly interpret that data as an error, as WebClient `onStatus` does (section 6).

### Why multiple error handlers can run

Reactive handlers are not mutually exclusive catch clauses. Each operator receives what its immediate upstream produces. It cannot catch errors generated later downstream.

```java
// Illustrative pipeline — not added to Bookstore.
Mono.<String>error(new IllegalArgumentException("invalid"))
        .doOnError(IllegalArgumentException.class, ex -> log.info("observed"))
        .onErrorMap(IllegalArgumentException.class,
                ex -> new IllegalStateException("mapped", ex))
        .onErrorResume(IllegalStateException.class,
                ex -> Mono.just("fallback"))
        .map(String::toUpperCase);
// Emits FALLBACK then completes.
```

```mermaid
flowchart TD
    A[IllegalArgumentException] --> B[doOnError logs same error]
    B --> C[onErrorMap transforms to IllegalStateException]
    C --> D{onErrorResume matches?}
    D -->|Yes| E[Subscribe to fallback]
    D -->|No| F[Propagate failure]
    E -->|Value| G[Normal map runs again]
    E -->|Empty success| H[Complete without value]
    E -->|Failure| I[New error reaches downstream handlers]
```

A second `onErrorMap(IllegalArgumentException.class, ...)` after the first mapping would not match an `IllegalStateException`. A broad handler could still match. When fallback fails, a later matching operator may handle the new failure. Upstream operators will not see an error generated by their downstream neighbors. Normal `map` and `flatMap` are skipped until a value is produced by successful recovery. Recovery replaces the failed sequence; it does not resume an already terminated source at the failing statement. Throwing from a logging or mapper callback can itself generate failure.

### Why a traditional try-catch is not enough

```java
// Illustrative: catches synchronous assembly failures only.
try {
    return authorWebClient.get().uri("/1").retrieve().bodyToMono(AuthorDTO.class);
} catch (RuntimeException ex) {
    return Mono.error(ex);
}
```

Once the method returns, the stack frame is gone; a later network error is an `onError` signal delivered to the subscriber. A catch around `subscribe()` is not a replacement either: signals can arrive later, and even synchronous reactive errors are generally delivered as signals. A blocking terminal call can throw to its caller, but blocking is not the solution for WebFlux. Use operators or framework exception handlers. Ordinary synchronous validation outside a publisher can still throw in the normal Java way; a mapper or deferred supplier can bring that work inside the reactive error flow.

## 6. HTTP error mapping and global handlers

`retrieve()` treats HTTP 4xx/5xx as errors by default. `WebClientResponseException` contains an HTTP error response (status, headers, body, and possibly a status-specific subclass); `WebClientRequestException` represents request/transport failures such as a failed connection and may wrap a lower-level cause. Decode errors and Reactor timeouts can be different exception types. Do not treat every failure as a remote HTTP response.

The relevant WebClient callback takes a `ClientResponse` and returns a publisher of a Throwable:

```java
ResponseSpec onStatus(Predicate<HttpStatusCode> statusPredicate,
        Function<ClientResponse, Mono<? extends Throwable>> exceptionFunction);
```

The function returns `Mono.just(exception)` to supply an exception **to WebClient**, which then signals that exception as a failure. Returning `Mono.empty()` suppresses status-as-error handling and lets the response proceed through normal decoding. This is why using `switchIfEmpty` inside the error-body decoder is important when you want to guarantee an error even if the response has no body. An invalid body can still cause a decoding exception before that fallback.

`defaultStatusHandler` in `WebClientConfig` matches 5xx, logs the status, and calls `response.createException()` to create a `WebClientResponseException`. Request-specific status handlers are applied before defaults; defaults run in registration order, then built-in status handling applies if no registered match. The custom 5xx handler adds logging rather than changing the basic exception type.

### Linking a book and retrieving authors

From `linkBookToAuthor` (same pattern in `getAuthorsFromBook`):

```java
.onStatus(HttpStatusCode::is4xxClientError, response -> {
    if (response.statusCode().value() == 404)
        return Mono.just(new ResourceNotFoundException("Author", authorId.toString()));

    return response.bodyToMono(ApiError.class)
            .map(apiError -> new IllegalArgumentException(apiError.message()))
            .switchIfEmpty(Mono.fromSupplier(() ->
                    new IllegalArgumentException("Invalid author-book mapping request")));
})
.toBodilessEntity()
.then();
```

`getAuthorsFromBook` uses the same 4xx strategy but labels 404 as a missing Book, then decodes successful bodies into a `Flux<AuthorDTO>`. Its 404 meaning is an assumption: AuthorService's join cannot prove book existence and its current functional routing does not explicitly map that exception to 404. AuthorService's simpler error record (`message`, `httpStatus`) and Bookstore's record (also `errors`) are not a shared schema; compatible decoding may work with missing fields but should not be assumed for arbitrary error bodies.

**Is explicit error handling for linking required?** Failure propagation is required to avoid falsely reporting success; the custom `onStatus` is optional because `retrieve()` already propagates 4xx/5xx. It is useful if the service deliberately translates known remote statuses into a local HTTP contract. Keep `then()` and the caller's `thenReturn(book)` so a mapping failure cannot look like success. A broad 4xx-to-400 mapping is a simplification; not every remote 4xx means the caller sent invalid input.

### Annotated global exception handling

`@RestControllerAdvice` applies to annotated WebFlux controllers, and `@ExceptionHandler` selects how to render errors. A matching exception handler generally prefers the most specific type within the same advice; cause matching and ordering across multiple advices can affect selection. This is different from Reactor operator chaining: each operator independently sees its upstream error, while the framework resolves a handler for a request failure. A handler may itself fail, in which case normal error infrastructure takes over where possible.

| Current handler | HTTP result |
| --- | --- |
| `ResourceNotFoundException` | 404 |
| `IllegalArgumentException` | 400 |
| `WebExchangeBindException` | 400 with field errors |
| `WebClientRequestException` | 503 |

`Mono<ResponseEntity<ApiError>>` wraps the intended response; `Mono.just` does not turn it into background work. No explicit handler for `WebClientResponseException` or exhausted-retry `RuntimeException` is present, so those failures are left to default framework handling (typically 500 for an otherwise unclassified failure). Logging is not recovery. A remote 503 response and a local connection failure do not automatically map to the same status. Do not expose arbitrary remote error bodies to clients in production. AuthorService's functional routes instead use router-level error filters; its `@RestControllerAdvice` is not their global fallback.

## 7. Timeouts and retries

### Timeouts apply at different layers

```
Subscribe -> pool acquire / DNS -> TCP connect -> send request -> receive response -> decode DTO
                                  | connect timeout |
                                                       | response read intervals |
|---------------- Mono.timeout(2s) before a value/completion --------------------|
```

| Type | What it limits | Common failure |
| --- | --- | --- |
| Connect timeout | Establishing a new TCP connection (not pool/DNS/HTTP response time) | Netty connect exception, potentially wrapped by WebClient |
| Response timeout | Reactor Netty time between network-level reads while receiving a response | Netty read timeout, potentially wrapped depending on stage |
| Reactor `Mono.timeout` | Time from subscription to the required upstream signal; here includes request and body decoding | `java.util.concurrent.TimeoutException` |

A pooled HTTP connection can skip the new TCP connection phase. TLS handshake, pool acquire and DNS can have their own timeouts. A response timeout is not necessarily a whole-response wall-clock budget: a long response can keep making progress. For Flux, timeout commonly measures gaps between emissions (including the initial wait); for Mono, the value or empty completion ends the wait. Cancellation on a timeout requests upstream cancellation, but the remote service may already have committed.

The current `WebClientConfig` does **not** explicitly configure Reactor Netty connect or response timeouts. Only `createAuthor` has `.timeout(Duration.ofSeconds(2))`; neither mapping nor author lookup has this explicit timeout. The connector can still have its own defaults. A possible future setup (illustrative only) is:

```java
HttpClient httpClient = HttpClient.create()
        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 1000)
        .responseTimeout(Duration.ofSeconds(2));
WebClient.builder()
        .clientConnector(new ReactorClientHttpConnector(httpClient));
```

These illustrative values are not recommendations for every service; choose budgets from expected latency and reliability requirements.

### Retry configuration in `createAuthor`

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

`retry(2)` resubscribes for any eligible error by default; `retryWhen(Retry...)` supports selective retry, timing and exhaustion behaviour. Resubscription to the cold WebClient publisher sends another HTTP request, not a continuation of the old request. A retry delay is scheduled, not implemented as a blocking sleep. `Retry.backoff(2, 300ms)` means **one initial attempt + at most two retries**.

```
Without jitter (illustrative):
Attempt 1: 0s ------ 2s timeout
                        wait 300ms
Attempt 2:              2.3s ------ 4.3s timeout
                                       wait 600ms
Attempt 3:                             4.9s ------ 6.9s timeout
                                                    propagate exhaustion
```

Exponential backoff doubles nominal intervals (300ms, 600ms; a third retry would use 1200ms but this code permits only two). Default jitter factor is 0.5: randomization spreads simultaneous retries, bounded by configured min/max backoff. Thus actual timing differs from the idealized timeline; `.jitter(0)` disables jitter. No outer total deadline is configured here.

| Callback | Type / meaning |
| --- | --- |
| `.filter(...)` | `Predicate<Throwable>`; only a direct `TimeoutException` matches here |
| `.doBeforeRetry(...)` | `Consumer<Retry.RetrySignal>`; logs before each retry trigger |
| `.onRetryExhaustedThrow(...)` | `BiFunction<RetryBackoffSpec, Retry.RetrySignal, Throwable>`; chooses final failure |

`totalRetries()` is zero-based at the first retry signal; adding one produces the human-readable retry index. `signal.failure()` preserves the last cause. HTTP 400/500 and a `WebClientRequestException` wrapping a network exception are not the direct timeout type selected by this filter. Non-matching failures propagate immediately. The message saying the service is down is not proof of an outage; a timeout can have several causes.

### Operator order and time budgets

```
Current: request -> timeout(2s) -> retryWhen -> doOnError(WebClientResponseException)
                                      |
                              resubscribe upstream
Alternative: request -> retryWhen -> timeout(2s)
                                    overall wait for result including retry delays
```

In the current chain each retry resubscribes through `timeout`, resetting its per-attempt budget. Placing timeout after retry measures the composed result, and retry does not see that downstream timeout. If `onErrorMap(TimeoutException.class, ...)` is placed before the retry filter, it can hide the original type and prevent retry. Placing it after retry lets retry see original errors; after exhaustion the configured exception is already a RuntimeException, so a TimeoutException-only mapping will not match it. The actual implementation customizes the exhaustion error rather than using a separate `onErrorMap`.

The downstream `doOnError(WebClientResponseException.class, ...)` prints HTTP response details; it does not see intermediate failures swallowed by retries or the final exhaustion RuntimeException. `doBeforeRetry` logs retry events. A 5xx may be logged both by default status handling and by the final HTTP-specific observer; this is logging, not double recovery.

Only retry operations that can safely be repeated under uncertain results. Author creation tries to reuse an existing author by name, but its concurrent find-then-insert is not atomic. A POST is not inherently idempotent; a timeout can occur after the remote write. See the next sections for the association's stronger database-enforced idempotency.

## 8. Creating a book across two services

The workflow in `BookService.createBook` is deliberately explicit. Each dependent operation uses `flatMap` because it returns a publisher and needs a previous value.

```java
return bookRepository.existsByTitle(bookRequest.getTitle())
        .flatMap(exists -> {
            if (exists)
                return Mono.error(new IllegalArgumentException(
                        "Book with title:" + bookRequest.getTitle() + " already exists!"));
            return authorService.createAuthor(new AuthorDTO(null,
                    bookRequest.getAuthor(), "CREATED BY BOOK SERVICE"));
        })
        .flatMap(authorDTO -> {
            return bookRepository.save(Book.fromBookDTO(bookRequest))
                    .flatMap(book -> {
                        return authorService.linkBookToAuthor(authorDTO.id(), book.getId())
                                .thenReturn(book);
                    });
        })
        .map(BookDTO::fromBook);
```

The actual method also ends with `doOnSuccess` to log the book ID. Intermediate types:

| Step | Type | Why |
| --- | --- | --- |
| Check duplicate title | `Mono<Boolean>` | Decide whether to proceed |
| Create/reuse remote author | `Mono<AuthorDTO>` | Need remote author ID |
| Persist local book | `Mono<Book>` | Need generated book ID |
| Link both IDs | `Mono<Void>` | Only completion/failure needed |
| `thenReturn(book)` | `Mono<Book>` | Emit saved book after linking succeeds |
| `map(BookDTO::fromBook)` | `Mono<BookDTO>` | Return API representation |

An inner lambda captures `authorDTO` from its enclosing lambda, so both IDs are in scope when linking. `flatMap` on `Mono<Void>` would never receive a value; `thenReturn(book)` waits for successful completion instead. If mapping fails, its error skips `thenReturn` emission, `map` and the success log. `doOnSuccess` on a Mono also runs on empty success with a null argument; the current code assumes a non-empty result and could throw if that assumption changes. It is not an after-commit notification.

```mermaid
sequenceDiagram
    participant C as Client
    participant B as Bookstore
    participant BD as BookstoreDB
    participant A as AuthorService
    participant AD as AuthorDB
    C->>B: POST /books
    B->>BD: Begin local transaction; check title
    B->>A: POST /authors
    A->>AD: Find or create author; local commit
    A-->>B: AuthorDTO with ID
    B->>BD: Insert book (uncommitted)
    BD-->>B: Book with ID
    B->>A: POST /authors/{authorId}/books/{bookId}
    A->>AD: Insert association if absent; local commit
    A-->>B: Mapping success
    B->>BD: Commit local transaction
    B-->>C: 201 BookDTO
```

This diagram shows the intended successful path assuming transactional proxy interception and reactive transaction management. It does not mean the remote service participates in the Bookstore transaction. The author service can commit the association before Bookstore commits the book.

## 9. Transactions, concurrency and consistency

### Reactive transaction boundary

`@Transactional` on Bookstore `createBook` causes Spring's transactional proxy to wrap the returned publisher. With `ReactiveTransactionManager` and R2DBC, transaction resources are bound to Reactor Context, not simply a thread-local connection. Subscription starts the local transaction; participating repository operations use the transaction-bound connection; completion triggers commit or rollback rules. Independent subscriptions, separate databases, and HTTP calls are not automatically enlisted. The controller constructs its HTTP response from the transactional service result. Transactional write methods must be invoked through the Spring proxy for interception; ordinary self-invocation can bypass it.

```mermaid
flowchart TD
    A[Subscribe to transactional service] --> B[Begin BookstoreDB transaction]
    B --> C[Check title, remote author call, local insert, remote link]
    C -->|Successful completion| D[Commit local DB]
    C -->|Unchecked failure / rollback rule| E[Rollback local DB]
    C -->|Checked failure without rollback rule| F[May commit local DB and propagate error]
    C -->|Cancellation| G[Rollback in modern reactive Spring]
    D --> H[Return success if commit succeeds]
```

Default rollback rules include `RuntimeException` and `Error`, not arbitrary checked exceptions. Here `ResourceNotFoundException extends Exception`, so a mapped remote 404 after insertion can propagate **without triggering the default local rollback**. `IllegalArgumentException` and most WebClient runtime errors normally trigger rollback. Spring can be configured with `rollbackFor`, a different global rollback default, or an unchecked domain exception; none has been added. A rollback is still possible for other reasons (e.g. DB rollback-only state), so checked exception does not guarantee commit either. Avoid recovering a failure inside the transaction to a successful publisher unless committing is intended. HTTP advice runs outside the service transaction and does not retroactively change its outcome.

### Separate databases and failure scenarios

| Failure | BookstoreDB | AuthorDB |
| --- | --- | --- |
| Remote author call fails before local insert | No new book | Author might already exist/commit despite lost response |
| Local insert fails | No committed new book if rolled back | Author may remain |
| Mapping call fails after book insert | Rollback for eligible error; checked-error caveat above | Link may have committed before response was lost |
| Remote mapping succeeds, local commit fails | Book not reliably committed | Mapping may remain with nonexistent book ID |

There is no cross-database FK from `author_books.book_id` to BookstoreDB and no shared atomic transaction. AuthorDB owns authors and mapping; BookstoreDB owns books. The `Book.author` string also duplicates author information and is not synchronized by the relationship. That may be acceptable in a learning project but needs an explicit ownership/denormalization decision in a real system. Holding a local transaction/pooled connection across remote calls also increases transaction duration and pool pressure. Production could use a deliberately designed consistency workflow (such as compensation or asynchronous coordination), but no saga/outbox or other new architecture is implemented.

### Race conditions and idempotency

```mermaid
sequenceDiagram
    participant A as Request A
    participant B as Request B
    participant D as BookstoreDB
    A->>D: existsByTitle(X) = false
    B->>D: existsByTitle(X) = false
    A->>D: INSERT X
    B->>D: INSERT X
    Note over D: Current schema has no UNIQUE title constraint
    D-->>A: Can succeed
    D-->>B: Can succeed too
```

A pre-check is not a concurrency guard. With the current table, both transactions may insert the same title. A unique constraint (if title uniqueness is the intended domain rule) gives database-level enforcement; the application should map the specific violation appropriately. A duplicate check can still be useful for a friendly error but does not replace a constraint. Normalizing title/author strings and deciding what constitutes the same book is a domain decision.

The AuthorService association table has composite PK `(author_id, book_id)` and `ON CONFLICT ... DO NOTHING`, so repeating the same valid mapping leaves one row even with concurrent requests. The author table has a unique name, but its read-then-save can still fail on a race. Idempotency of the mapping does not make the full create-book operation idempotent: repeated POSTs can create duplicates or return a different error, and a client losing the response cannot know what committed. A stable idempotency key and appropriate persistence/constraints could address that in production, subject to design approval.

## 10. Review findings — not implemented

- **Rollback semantics:** decide whether every mapping failure should roll back the local book, including the checked `ResourceNotFoundException`. Keep failure propagation; approve rollback rule/exception changes separately.
- **Remote error contracts:** current explicit mapping 404 assumes an author/book is absent. Functional AuthorService may not produce that 404; 4xx error bodies may be incompatible, and 5xx/retry exhaustion are not explicitly mapped to a gateway/service-unavailable response. Align contracts before changing mapping logic.
- **Concurrency and retries:** no unique book-title constraint; remote get-or-create is race-prone. Timeout retry can repeat an operation that already committed. Add constraints and define idempotency semantics before broadening retries. Only author creation has an explicit Reactor timeout; a shared policy or per-operation budget can be considered.
- **Distributed consistency:** local rollback cannot undo remote commits. A mapping can be orphaned if book commit fails, especially given the absence of a cross-service FK. Avoid treating the sequence as a distributed transaction.
- **Input/response contracts:** `getAuthorsByBookID` does not verify local book existence; price range does not validate ordering; DTO validation is asymmetric across services (Bookstore author has no size constraint, AuthorService requires 3–20 characters). `doOnSuccess` assumes a non-null DTO. Consider whether duplicate title should be 409 and exact price representation should use `BigDecimal`.
- **Operational hygiene:** Bookstore startup drops/recreates books, while AuthorService preserves mappings. Seeds may therefore reference stale or reused IDs. Externalize base URL and credentials for deployments; use migrations, standard application logger rather than a Reactor Netty internal logger, and avoid printing full remote error bodies / debug SQL parameters indiscriminately. None of these functional/configuration changes was made.

## 11. Official references

- [Reactor reference and error handling](https://projectreactor.io/docs/core/release/reference/) / [Mono API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Mono.html) / [Flux API](https://projectreactor.io/docs/core/release/api/reactor/core/publisher/Flux.html) / [RetryBackoffSpec](https://projectreactor.io/docs/core/release/api/reactor/util/retry/RetryBackoffSpec.html)
- [Java Function](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/function/Function.html)
- [Spring WebFlux annotated controllers](https://docs.spring.io/spring-framework/reference/web/webflux/controller.html), [validation](https://docs.spring.io/spring-framework/reference/web/webflux/controller/ann-validation.html), [exception handlers](https://docs.spring.io/spring-framework/reference/web/webflux/controller/ann-exceptions.html)
- [Spring WebClient retrieve](https://docs.spring.io/spring-framework/reference/web/webflux-webclient/client-retrieve.html), [client configuration](https://docs.spring.io/spring-framework/reference/web/webflux-webclient/client-builder.html), [ResponseSpec API](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/web/reactive/function/client/WebClient.ResponseSpec.html)
- [Reactor Netty HTTP client](https://projectreactor.io/docs/netty/release/reference/http-client.html)
- [Spring Data R2DBC persistence](https://docs.spring.io/spring-data/relational/reference/r2dbc/entity-persistence.html), [mapping](https://docs.spring.io/spring-data/relational/reference/r2dbc/mapping.html), [entity callbacks](https://docs.spring.io/spring-data/relational/reference/r2dbc/entity-callbacks.html), [auditing](https://docs.spring.io/spring-data/relational/reference/r2dbc/auditing.html)
- [Spring reactive transaction annotations](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html), [rollback rules](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html), [programmatic transactions and cancellation](https://docs.spring.io/spring-framework/reference/data-access/transaction/programmatic.html)
- [PostgreSQL constraints](https://www.postgresql.org/docs/current/ddl-constraints.html), [default values](https://www.postgresql.org/docs/current/ddl-default.html), [INSERT](https://www.postgresql.org/docs/current/sql-insert.html)
