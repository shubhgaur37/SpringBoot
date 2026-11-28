# Module 19 — Learn Reactive Programming

Hands-on learning with Project Reactor, Spring Boot WebFlux, `Mono`, `Flux` and the Reactive Streams specification. Each demonstration in `M19LearnReactiveProgrammingApplication.java` focuses on a separate concept, from subscription and backpressure to asynchronous composition and error recovery.

## Contents

- [Running the demonstrations](#running-the-demonstrations)
- [1. Mono, Flux and lazy execution](#1-mono-flux-and-lazy-execution)
- [2. Subscriber, Subscription and backpressure](#2-subscriber-subscription-and-backpressure)
- [3. Lifecycle hooks](#3-lifecycle-hooks)
- [4. Basic operators](#4-basic-operators)
- [5. Map and flatMap](#5-map-and-flatmap)
- [6. Concat and merge](#6-concat-and-merge)
- [7. Zip](#7-zip)
- [8. Error handling](#8-error-handling)
- [9. Reactive number processor](#9-reactive-number-processor)
- [10. Delays, schedulers and threads](#10-delays-schedulers-and-threads)
- [Quick revision](#quick-revision)

## Running the demonstrations

The application implements `CommandLineRunner`. Select a demonstration by uncommenting its corresponding method call in `run()` and commenting out the currently active call. The supplied source keeps `reactiveNumberProcessor()` active.

| Method | Learning objective |
|---|---|
| `fluxMonoIntro()` | Publishers, subscription and blocking execution |
| `fluxFullSubscribe()` | Manual demand and backpressure |
| `fluxLifecycleHooks()` | Signal observation and terminal errors |
| `fluxOperators()` | Lazy operator composition |
| `flatMapLearn()` | Inner publishers and flattening |
| `concatAndMerge()` | Sequential and concurrent composition |
| `zipDemoCombinedOutput()` | Positional pairing |
| `errorHandling()` | Error observation, recovery and transformation |
| `reactiveNumberProcessor()` | Combined pipeline, asynchronous delays and collection |

Run the Spring Boot main class in IntelliJ, or run `./mvnw spring-boot:run` from the project root if the Maven wrapper and project dependencies are present. The Java file belongs in `src/main/java/com/Module19/M19_LearnReactiveProgramming/`.

The diagrams use Mermaid (rendered by GitHub) and plain-text timelines. Timing diagrams are conceptual, not measured traces.

The snippets in this README are illustrative; they are not additional changes to the application. Timing estimates exclude scheduling and processing overhead. Asynchronous examples may return from `subscribe()` before completion, so a standalone application must remain alive to observe their output.

## 1. Mono, Flux and lazy execution

**Demo:** `fluxMonoIntro()`

| Publisher | Number of emitted items |
|---|---|
| `Mono<T>` | Zero or one |
| `Flux<T>` | Zero to many (potentially infinite) |

Creating a publisher and subscribing to it are separate operations. Most operator callbacks execute only after subscription and the relevant demand/signals, rather than during pipeline assembly.

```java
Mono<String> favouriteFruit = Mono.just("MuskMelon");
favouriteFruit.subscribe((fruit) -> {
    System.out.println(fruit);
});
```

The lambda passed to `subscribe()` is a `Consumer<T>`: it accepts a value and returns nothing. `subscribe()` is called once here, while a Flux's consumer runs once per emitted item.

```java
public interface Consumer<T> {
    void accept(T t);
}
```

`Mono.just()` and `Flux.just()` emit already available values synchronously in the examples, using the subscribing thread (`main`). `just()` captures its values at assembly time; the argument to `Mono.just(fetchUser())` is evaluated immediately. For deferred work, use `Mono.fromSupplier(() -> fetchUser())`, `Mono.fromCallable(() -> fetchUser())` or `Mono.defer(...)` as appropriate. `Callable.call()` can throw checked exceptions; ordinary failures during its execution are signalled as `onError`. A null result from `fromCallable()` or `fromSupplier()` completes the Mono empty.

### Visual example: assembly versus subscription

```mermaid
flowchart TD
    A["Assembly: create Mono or Flux"] --> B["Attach operators: map, filter, hooks"]
    B --> C["Call subscribe()"]
    C --> D["Establish subscription and request demand"]
    D --> E["Emit and process items"]
    E --> F{"Terminal signal"}
    F -->|Success| G["onComplete()"]
    F -->|Failure| H["onError()"]
```

Assembly describes the work; subscription and demand allow the synchronous source in this example to start delivering items. The diagram does not imply that a new thread is created.

### Blocking versus asynchronous execution

The fruit demo calls `Thread.sleep(1000)` inside its subscriber. With five fruits, the main thread takes approximately five seconds to finish the synchronous subscription. It cannot process the next fruit until the current consumer invocation returns.

- `Thread.sleep()` places the executing thread in `TIMED_WAITING`; it remains unavailable for other application work.
- Using `Mono` or `Flux` does not automatically make blocking code non-blocking or introduce additional threads.
- Offloading a blocking operation to another thread makes it asynchronous relative to the caller, but that worker remains occupied while the operation blocks.
- `delayElements()` and `delayElement()` instead schedule an emission for a later time without dedicating a thread to waiting.

**Blocking versus scheduled waiting (one-second example):**

```text
Blocking sleep:
main       [======= thread occupied: 1s =======] process item

Non-blocking delay:
main       schedule timer -> free to perform other work
Timer      [......... pending for 1s .........]
worker                                          emit item
```

The dotted interval represents a pending timer, not a sleeping worker dedicated to the item.

## 2. Subscriber, Subscription and backpressure

**Demo:** `fluxFullSubscribe()`

The Reactive Streams interaction involves a `Publisher`, a `Subscriber` and a `Subscription`. The subscription lets the subscriber communicate demand and cancellation upstream.

| Subscriber callback | Purpose |
|---|---|
| `onSubscribe(Subscription)` | Establish the subscription; request initial items |
| `onNext(T)` | Receive one emitted item |
| `onError(Throwable)` | Receive a terminal error |
| `onComplete()` | Receive successful termination |

`onNext()` receives one item per invocation, even after `request(2)`. For `Flux<List<String>>`, the item itself is a list. `onError()` and `onComplete()` are terminal and do not require outstanding demand. A publisher may complete even if there is unused demand.

### Visual example: subscription and demand

```mermaid
sequenceDiagram
    participant S as Subscriber
    participant P as Publisher
    S->>P: subscribe(subscriber)
    P->>S: onSubscribe(subscription)
    S->>P: request(2)
    P->>S: onNext(Mango)
    P->>S: onNext(Apple)
    Note over S,P: No further demand in this illustrative example
    S->>P: request(3)
    P->>S: onNext(Banana)
    P->>S: onNext(Kiwi)
    P->>S: onNext(Pineapple)
    P->>S: onComplete()
```

This illustrates requesting in batches, not the demo's actual strategy of requesting two more after every item. Demand flows upstream; item and terminal signals flow downstream.

### Why backpressure is required

Suppose a producer generates 10,000 items per second while a consumer handles only 100. Without demand control or an appropriate overflow strategy, excess data can accumulate, increasing memory consumption and latency and potentially causing an `OutOfMemoryError`.

Backpressure lets a subscriber communicate how many additional items it is prepared to receive.

| Operation | Meaning |
|---|---|
| `subscription.request(1)` | Request one additional item |
| `subscription.request(2)` | Request two additional items |
| `subscription.request(100)` | Request 100 additional items |
| `subscription.request(Long.MAX_VALUE)` | Unbounded demand |
| `subscription.cancel()` | Request cancellation of the subscription |

### Demand in the current implementation

The demo requests two items in `onSubscribe()` and two additional items for every item consumed in `onNext()`.

| Event | Conceptual outstanding demand |
|---|---:|
| Initial `request(2)` | 2 |
| Receive Mango | 1 |
| Request two more | 3 |
| Receive Apple | 2 |
| Request two more | 4 |

The outstanding demand grows because each consumed item adds two credits. This is **not** batch processing in groups of two. If the subscriber requested only two items initially and never requested more, the five-fruit source would deliver Mango and Apple and await further demand.

Calling `subscribe()` or `subscribe(consumer)` in these examples requests `Long.MAX_VALUE` by default. Unbounded demand does not mean simultaneous emissions: each item still has its own `onNext()` signal.

When demand is zero, a compliant publisher cannot deliver further items to that subscriber. No thread needs to block while awaiting demand. The underlying source may still produce data; buffering, dropping or signalling an overflow error depends on the source and strategy.

Backpressure is separate from threading, asynchronous execution, non-blocking execution and rate limiting. The custom subscriber in the demo is still synchronous.

## 3. Lifecycle hooks

**Demo:** `fluxLifecycleHooks()`

Lifecycle hooks observe signals and perform side effects, such as logging, debugging or monitoring, at their respective positions in a pipeline.

| Hook | Callback type | Invoked when |
|---|---|---|
| `doOnSubscribe()` | `Consumer<Subscription>` | A subscription is established |
| `doOnNext()` | `Consumer<T>` | An item passes through the operator |
| `doOnComplete()` | `Runnable` | The Flux completes successfully |
| `doOnError()` | `Consumer<Throwable>` | An upstream error is received |

The demo throws a `RuntimeException` when `map()` processes Pineapple. Mango, Apple, Banana and Kiwi reach `doOnNext()`. Pineapple does not; `doOnError()` logs the failure, and `doOnComplete()` does not execute.

`doOnError()` observes an error but does not recover from or consume its terminal signal. The error continues downstream. With the demo's intentionally empty `subscribe()`, Reactor reports `ErrorCallbackNotImplemented` through its default error reporting mechanism.

**Signal trace for the lifecycle demo:**

```text
Source:      Mango -> Apple -> Banana -> Kiwi -> Pineapple
map():       Mango -> Apple -> Banana -> Kiwi -> ERROR
 doOnNext:   Mango -> Apple -> Banana -> Kiwi
 doOnError:                                      log error
 doOnComplete:                                   not called
 Subscriber:                                     onError
```

The error signal travels through the observation hook to the subscriber.

An error consumer can handle the terminal signal:

```java
.subscribe(
    (fruit) -> {},
    (throwable) -> log.error(throwable.getMessage())
);
```

The subscription still terminates; handling an error in the final subscriber is not recovery. See [Error handling](#8-error-handling).

## 4. Basic operators

**Demo:** `fluxOperators()`

`Flux.range(start, count)` creates consecutive integers; `Flux.range(1, 10)` produces 1 through 10.

```java
consecutiveNumberStream = consecutiveNumberStream
        .map(num -> num * num)
        .filter((square) -> square % 2 == 0)
        .doOnNext(num -> log.info("Emitted Number From Stream: {}", num));

consecutiveNumberStream.subscribe();
```

- `map()` accepts a `Function` and transforms an item.
- `filter()` accepts a `Predicate` and passes an item only if its condition is true.
- `doOnNext()` accepts a `Consumer` and observes items without changing their values.

Each item flows through the applicable operators in sequence; the entire range is not squared before filtering begins. The demo runs synchronously and emits `4, 16, 36, 64, 100`.

Assembly creates the pipeline, while subscription and demand trigger its processing. Operators return publishers that can be chained; their existence does not imply asynchronous execution.

### Visual example: one item through the pipeline

```mermaid
flowchart LR
    A["Input: 2"] --> B["map: 2 × 2 = 4"]
    B --> C{"filter: even?"}
    C -->|Yes| D["doOnNext: log 4"]
    D --> E["Subscriber receives 4"]
    C -->|No| F["Discard item"]
```

For input `3`, the square is `9` and the filter discards it. The pipeline processes each item through the applicable operators, not the whole range through each operator in batches.

## 5. Map and flatMap

**Demo:** `flatMapLearn()`

`map()` transforms an item into another value. If that value happens to be a publisher, `map()` treats it as an ordinary object; it does not subscribe to it. `Flux.flatMap()` transforms an item into an inner publisher, subscribes to it and merges its emissions into the resulting Flux.

```java
names.flatMap(name -> Flux.<Object>just(name, name.length()))
        .doOnNext((item) -> log.info("Stream emitted item: {}", item.toString()))
        .subscribe();
```

The outer publisher emits names; the inner publishers emit each name and its length.

| Outer emission | Inner publisher |
|---|---|
| Alice | `Flux.just("Alice", 5)` |
| Bob | `Flux.just("Bob", 3)` |
| Charlie | `Flux.just("Charlie", 7)` |
| Yash | `Flux.just("Yash", 4)` |

The explicit `<Object>` accommodates both `String` and `Integer`; otherwise Java may infer a more complex intersection type from their common interfaces.

The following patterns illustrate the same mapping and flattening concept in this example:

```java
.map(name -> Flux.<Object>just(name, name.length()))
.flatMap(innerFlux -> innerFlux)
```

```java
.flatMap(name -> Flux.<Object>just(name, name.length()))
```

### Visual example: mapping versus flattening

```mermaid
flowchart TD
    A["Outer Flux: Alice, Bob"] --> B["map(name → Flux.just(name, length))"]
    B --> C["Flux of inner Flux objects"]
    A --> D["flatMap(name → Flux.just(name, length))"]
    D --> E["Inner Flux: Alice, 5"]
    D --> F["Inner Flux: Bob, 3"]
    E --> G["Merged Flux of values: Alice, 5, Bob, 3"]
    F --> G
```

The output shown is for immediate synchronous inner publishers. With delayed inner publishers, the merged order is not guaranteed.

### Ordering and concurrency

`flatMap()` can subscribe to subsequent inner publishers without waiting for previous ones to complete, up to its concurrency limit. It does not guarantee ordering across inner publishers and does not automatically create threads or asynchronous boundaries.

Restaurant analogy: customers place orders (outer publisher), kitchens prepare orders (inner publishers), and the waiter delivers ready orders (`flatMap`). If Alice's order takes three seconds, Bob's one second and Charlie's two seconds, concurrently started orders can be delivered Bob, Charlie, Alice.

In the supplied demo, the inner publishers emit immediately and synchronously, so the output is `Alice, 5, Bob, 3, Charlie, 7, Yash, 4`.

| Operator | Inner subscriptions | Source order preserved? |
|---|---|---|
| `flatMap()` | May overlap | Not guaranteed |
| `concatMap()` | Sequential | Yes |
| `flatMapSequential()` | May overlap; buffers as needed | Yes |

**Restaurant analogy — concurrent preparation:**

```text
Time (s)    0         1         2         3
Alice       [-----------------------------] ready
Bob         [---------] ready
Charlie     [-------------------] ready

Order placed:     Alice, Bob, Charlie
Order delivered:  Bob, Charlie, Alice
```

The waiter (`flatMap`) delivers ready results rather than waiting for the first order. `concatMap()` would start each preparation only after the previous one completed; `flatMapSequential()` could start them concurrently but release the results in original order.

### Empty publishers and null values

`Flux.flatMap()` can produce zero, one or multiple emissions for each input. Reactive Streams does not allow null emissions. Return an empty publisher instead of null:

```java
.flatMap(name -> {
    if (name.equals("Bob"))
        return Flux.empty();
    return Flux.<Object>just(name, name.length());
})
```

Bob's inner publisher completes without emitting an item. The resulting emissions are Alice, 5, Charlie, 7, Yash, 4. `Mono.empty()` and `Flux.empty()` both emit zero items; returning null from the mapper results in an error (`NullPointerException`). `Mono.flatMap()` has a different cardinality contract: it returns a Mono, not a multi-item Flux.

### Java Streams versus Reactive Streams

Both support lazy mapping and flattening. Java Stream's `flatMap()` consumes inner Java streams; Reactor subscribes to inner publishers and merges their emissions. Java Streams execute when a terminal operation is invoked and are not Reactive Streams publishers. They do not have the Reactive Streams `Subscription.request(n)` demand protocol. A Java Stream instance is single-use, whereas the `Flux.just()` instances in these demos support independent subscriptions.

## 6. Concat and merge

**Demo:** `concatAndMerge()`

| Operator | Subscription behaviour | Emission order |
|---|---|---|
| `Flux.concat(names, movies)` | Wait for each source to complete before subscribing to the next | All names, then all movies |
| `movies.concatWith(names)` | Append names after movies complete | All movies, then all names |
| `Flux.merge(names, movies)` | Subscribe without waiting for preceding sources to complete | Can interleave |
| `movies.mergeWith(names)` | Merge both sources | Can interleave |

The publishers can contain different numbers of items. Concatenation waits for successful completion; a source that never completes prevents subscription to the next source. Merge does not guarantee ordering across sources, but preserves each individual source's emission order. Immediate synchronous sources may make merge look like concat; neither operator automatically introduces multithreading.

### Delayed publishers

The demo introduces delays of 300ms for five names and 500ms for four movies. `delayElements()` is non-blocking and uses Reactor's parallel scheduler by default.

| Composition | Approximate duration |
|---|---:|
| `movies.concatWith(names)` | (4 × 500ms) + (5 × 300ms) = 3500ms |
| `names.mergeWith(movies)` | max(5 × 300ms, 4 × 500ms) = 2000ms |

Concat remains sequential despite asynchronous emissions. Merge allows the two sequences to overlap. The delayed concat example is intentionally commented out so that its logs do not interleave with the active delayed merge subscription.

**Timeline — delayed concat versus merge:**

```text
concatWith (movies first):
Movies    [-------- 2000ms --------]
Names                               [---- 1500ms ----]
Time      0                        2000              3500ms

mergeWith:
Movies    [-------- 2000ms --------]
Names     [---- 1500ms ----]
Time      0              1500     2000ms
```

The bars represent the lifetime of each subscription, including pending timers, not continuous CPU execution. Merge can interleave the names and movies while concat cannot.

### Reusability

```java
movies.concatWith(movies).subscribe();
```

This subscribes to the same reusable publisher twice, emitting each movie twice overall. Each subscription has independent state and demand. Assembling the above pipeline does not itself emit movies. Not every Flux is reusable: a unicast source or a Flux created from an already-used Java Stream can have different constraints.

## 7. Zip

**Demo:** `zipDemoCombinedOutput()`

```java
Flux<String> names = Flux.just("Alice", "Bob", "Charlie");
Flux<Integer> scores = Flux.just(85, 92, 78, 53);

names.zipWith(scores)
        .map((combined_items_tuple) -> combined_items_tuple.getT1()
                + " scored " + combined_items_tuple.getT2())
        .subscribe((item) -> System.out.println(item));
```

`zipWith()` pairs corresponding items by position and returns `Flux<Tuple2<String, Integer>>`. It needs an item from both publishers before it can emit a pair. `getT1()` and `getT2()` access the respective values. The publishers may have different data types and lengths; the shortest source limits the number of pairs.

```text
Alice scored 85
Bob scored 92
Charlie scored 78
```

Score 53 is not paired. Zip preserves positional pairing even with asynchronous sources and does not automatically introduce multithreading. `Flux.zip(names, scores)` is the static alternative and also supports combining more than two publishers.

### Visual example: positional pairing

```text
Names:    Alice       Bob        Charlie
            |          |            |
Scores:     85         92           78       53 (unpaired)
            |          |            |
zipWith: (Alice,85) (Bob,92) (Charlie,78)
            |          |            |
map:     Alice      Bob scored   Charlie
         scored 85  92           scored 78
```

Zip matches by position, not by arrival time.

## 8. Error handling

**Demo:** `errorHandling()`

`onError()` and `onComplete()` are terminal signals. Once an upstream sequence fails, recovery operators replace the failed sequence rather than resume it from the point of failure. In the demo, Bob triggers a `RuntimeException`; Charlie, Yash and Shubh are not processed in that failed upstream subscription. Each of the three separate subscriptions starts again from Alice.

### Visual example: three responses to the same upstream error

```mermaid
flowchart TD
    A["Alice emitted successfully"] --> B["Bob: map throws RuntimeException"]
    B --> C["Upstream terminates; remaining names not processed"]
    C --> D["onErrorReturn"]
    C --> E["onErrorResume"]
    C --> F["onErrorMap"]
    D --> G["Emit Default Value"]
    E --> H["Emit Cuty, Krishna, Sagar"]
    F --> I["Transform into NameException"]
    G --> J["onComplete()"]
    H --> J
    I --> K["onError(NameException)"]
```

The three branches represent independent subscriptions, not three operators chained together. Alice is delivered before any recovery or transformation.

### onErrorReturn()

```java
.onErrorReturn("Default Value")
```

Intercepts an upstream error and emits one static fallback value, then completes successfully. It does not replace just the failing item and proceed through the remaining source items.

```text
Alice -> Default Value -> onComplete()
```

### onErrorResume()

```java
.onErrorResume((throwable) -> {
    log.error("Error: {}", throwable.getMessage());
    return Flux.just("Cuty", "Krishna", "Sagar");
})
```

Receives the exception and returns a fallback publisher, whose emissions Reactor forwards downstream. A Flux fallback can emit zero, one or many items; a Mono fallback emits zero or one.

```text
Alice -> Cuty -> Krishna -> Sagar -> onComplete()
```

If the fallback fails, its error propagates downstream. The same `onErrorResume()` does not recursively handle errors from its own fallback publisher. Another downstream recovery operator may handle them:

```java
.onErrorResume(throwable -> fallbackPublisher)
.onErrorReturn("Default Value")
```

#### Java Function interface

```java
public interface Function<T, R> {
    R apply(T t);
}
```

`T` is the input type and `R` is the return type. The mapper is a function, not the returned publisher itself.

#### Internal implementation of Flux.onErrorResume()

```java
public final Flux<T> onErrorResume(
        Function<? super Throwable, ? extends Publisher<? extends T>> fallback) {
    return onAssembly(new FluxOnErrorResume(this, fallback));
}
```

- `? super Throwable`: the input can be `Throwable` or a supertype such as `Object`.
- `? extends Publisher<? extends T>`: the output must be a publisher emitting items of type `T` or a subtype of `T`.
- Simplified representation: `Function<Throwable, Publisher<T>>`.
- `this` is the upstream publisher on which the operator is invoked.
- `FluxOnErrorResume` stores the upstream publisher and fallback function.
- `onAssembly()` supports assembly hooks, instrumentation and debugging; it does not subscribe or invoke the fallback.

When an upstream error arrives during execution, Reactor effectively calls `fallback.apply(throwable)` and subscribes to the returned publisher. This function is not executed during normal successful processing.

### onErrorMap()

```java
.onErrorMap((throwable) -> {
    return new NameException("Name:" + throwable.getMessage());
})
```

Transforms an exception into another exception. It does not recover from the error. The implementation discussed in the demo uses the error-resume mechanism internally:

```java
public final Flux<T> onErrorMap(
        Function<? super Throwable, ? extends Throwable> mapper) {
    return onErrorResume(e -> Mono.error(mapper.apply(e)));
}
```

The upstream RuntimeException reaches the mapper; `mapper.apply(e)` returns a `NameException` object; `Mono.error()` creates an error-producing fallback publisher; Reactor subscribes to it and propagates `onError(NameException)` downstream.

**It does have a fallback publisher.** The fallback publisher terminates with an error instead of supplying data or completing successfully.

| Fallback publisher | Signals |
|---|---|
| `Flux.just(...)` | `onNext()` for each item, then `onComplete()` |
| `Mono.empty()` | `onComplete()` only |
| `Mono.error(...)` | `onError()` only |

The transformed error can still be recovered downstream:

```java
.onErrorMap(e -> new NameException(e.getMessage()))
.onErrorReturn("Default Value")
```

**Internal error transformation flow:**

```mermaid
flowchart TD
    A["map throws RuntimeException"] --> B["Upstream onError(originalException)"]
    B --> C["onErrorResume invokes fallback function"]
    C --> D["mapper.apply(e) returns NameException object"]
    D --> E["Mono.error(mappedException)"]
    E --> F["Subscribe to error-producing fallback"]
    F --> G["Downstream onError(NameException)"]
    G --> H{"Error consumer supplied?"}
    H -->|Yes| I["Handle terminal error"]
    H -->|No| J["Default error reporting: ErrorCallbackNotImplemented"]
```

In the discussed `Flux.onErrorMap()` implementation, the fallback is a real publisher. It signals an error rather than emitting replacement data.

#### Returning versus throwing an exception

`NameException extends Exception`, making it a checked exception. The `Function.apply()` signature does not declare checked exceptions, so throwing a checked exception directly from this lambda would require handling it. Returning an exception object is valid and does not require `try-catch` or a `throws` declaration.

Java captures an exception object's stack trace during construction by default, even when it is returned instead of thrown. The earlier trace pointing to `return new NameException(...)` therefore records where the exception was created; it does not mean the return was unreachable.

The current constructor takes only a message. It does not explicitly chain the original exception as the cause. This is retained exactly as written in the application.

### Default error handling and onErrorDropped

Without an error consumer in the final subscription, the error in this demo previously produced:

```text
Operator called default onErrorDropped
reactor.core.Exceptions$ErrorCallbackNotImplemented: ...NameException: Name:Bob throws error
```

The stack trace included the mapper lambda, `Flux.lambda$onErrorMap$0` and `FluxOnErrorResume$ResumeSubscriber.onError`, reflecting the internal error transformation. `ErrorCallbackNotImplemented` wraps the terminal error when no error callback is implemented; `onErrorDropped` may also be used in other situations.

The current source supplies an error consumer for `onErrorMap()`:

```java
.subscribe(
    name -> log.info("Name is: {}", name),
    throwable -> log.error("Error: {}", throwable.getMessage())
);
```

Expected sequence: Alice followed by the logged `Name:Bob throws error`. This handles the terminal error without recovering from it.

### Why traditional try-catch is not a substitute

Traditional Java exception handling is stack-based; reactive error handling is signal-based. Operator callbacks generally execute during subscription rather than assembly. A `try-catch` around the assembly cannot catch failures that occur later during execution. Even wrapping `subscribe()` is not sufficient: Reactor generally converts ordinary operator exceptions into `onError()` signals rather than throwing them back to the caller, including in synchronous pipelines.

Asynchronous callbacks can also execute on a different thread after the subscribing method returns; a caller's `try-catch` cannot catch exceptions on another thread's stack. Traditional `try-catch` remains appropriate for imperative operations inside callbacks or exceptions thrown directly during assembly.

### Error operator comparison

| Operator | Role | Recovers? |
|---|---|---|
| `doOnError()` | Observe error; perform side effect | No |
| `onErrorReturn()` | Emit static fallback | Yes |
| `onErrorResume()` | Subscribe to fallback publisher | If fallback succeeds |
| `onErrorMap()` | Transform exception | No |
| `onErrorComplete()` | Replace error with successful completion | Yes |
| Subscriber error consumer | Handle final error signal | No |

Operator placement matters: a recovery operator handles upstream errors, not errors in operators located downstream of it. None of these error-handling operators automatically adds threads or asynchronous execution.

## 9. Reactive number processor

**Demo:** `reactiveNumberProcessor()` — the active homework pipeline.

```java
Mono<List<Integer>> collectNumbersPipeline = Flux.range(1, 20)
      .filter(num -> num % 2 == 0)
      .map(num -> num * 10)
      .flatMap(num -> Mono.just(num).delayElement(Duration.ofMillis(500)))
      .skip(2)
      .doOnSubscribe((subscription) -> {
         log.info("Subscribed to Number Stream");
      })
      .doOnNext((num) -> {
         log.info("----Do On Next----");
         System.out.println("Emitted Number:" + num);
      })
      .doOnComplete(() -> log.info("----Stream Completed----"))
      .doOnError((throwable -> log.error("Error occurred: {}", throwable.getMessage())))
      .collectList()
      .onErrorReturn(List.of(999));

collectNumbersPipeline.subscribe(
      collectedNumbers -> log.info("Final List: {}", collectedNumbers)
);
```

The range emits 1–20, the filter retains ten even numbers, and map transforms them into 20, 40, ..., 200. Each inner Mono schedules a 500ms delay; `flatMap()` merges the delayed results. `skip(2)` discards the first two merged emissions, not necessarily 20 and 40. The hooks observe the remaining eight numbers on a successful run. The final list is emitted once.

Possible output (not guaranteed ordering):

```text
Final List: [60, 80, 100, 120, 140, 160, 180, 200]
```

### Visual example: complete number-processing pipeline

```mermaid
flowchart TD
    A["Flux.range: 1 to 20"] --> B["filter: 2, 4, ..., 20"]
    B --> C["map: 20, 40, ..., 200"]
    C --> D["flatMap: ten independent delayed Monos"]
    D --> E["Merge emissions; order not guaranteed"]
    E --> F["skip(2): retain eight items"]
    F --> G["Lifecycle hooks observe signals"]
    G --> H["collectList: Mono of List"]
    H -->|Success| I["Emit collected list"]
    H -->|Upstream error| J["onErrorReturn: emit list 999"]
    I --> K["Subscriber logs final list"]
    J --> K
```

The success branch emits eight numbers; the recovery branch emits the single list `[999]`. The diagram describes the existing pipeline, not a change to the code.

### collectList()

```java
public final Mono<List<T>> collectList()
```

`collectList()` accumulates all upstream items and emits one list upon successful upstream completion. It converts `Flux<Integer>` into `Mono<List<Integer>>`. An empty successful Flux yields an empty list; a failing Flux yields `onError()` and discards the partially accumulated list.

Unlike Java Stream's terminal `collect()`, Reactor's `collectList()` returns a publisher; it does not itself trigger execution. It retains items in memory until completion, so consider the memory cost and lack of completion with large or infinite publishers.

### Why onErrorReturn(List.of(999)) follows collectList()

Before collection the type is `Flux<Integer>`; the fallback must be an Integer. After collection the type is `Mono<List<Integer>>`; the fallback must be a List of Integers. Operator placement also changes recovery semantics.

Suppose 60 and 80 have already been emitted and the sequence then fails:

| Placement | Final list |
|---|---|
| `.onErrorReturn(999).collectList()` | `[60, 80, 999]` |
| `.collectList().onErrorReturn(List.of(999))` | `[999]` |

The second form discards the partial list and recovers with a whole new fallback list. This is the intended homework behaviour. The current source contains no deliberately failing number; the fallback is there to handle an upstream failure if one occurs.

**Visual comparison — fallback placement:**

```text
Upstream: 60 -> 80 -> ERROR

Before collection:
    onErrorReturn(999) -> 60 -> 80 -> 999 -> complete
    collectList()     -> [60, 80, 999]

After collection:
    collectList()     -> discard partial [60, 80] -> ERROR
    onErrorReturn(List.of(999)) -> [999] -> complete
```

Both recover downstream, but only the first retains the successfully emitted values.

### Hook placement and completion

`doOnNext()` is after `skip(2)`, so skipped items are not logged. `doOnComplete()` and `doOnError()` are before `collectList()` and recovery; they observe that upstream sequence, not the final Mono's recovered outcome. If the upstream fails, `doOnError()` logs it and `doOnComplete()` does not run, even though the downstream Mono may successfully emit `[999]` and complete.

If final recovered completion needs to be observed, a Mono-level success hook can be added after recovery (not added to the supplied source). `subscribe()` prints the final list; an empty `subscribe()` would trigger the pipeline without printing that list.

## 10. Delays, schedulers and threads

The key distinction: **`flatMap()` enables overlapping inner subscriptions, while `delayElement()` supplies the asynchronous, non-blocking delay.** `flatMap()` itself does not schedule work on a thread pool.

### Sequential outer delay versus concurrent inner delays

```java
Flux.range(1, 3)
        .delayElements(Duration.ofMillis(500))
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

The outer delay spaces out emissions sequentially. One item is released around 500ms, the next around 1000ms, and the third around 1500ms.

```java
Flux.range(1, 3)
        .flatMap(num -> Mono.just(num).delayElement(Duration.ofMillis(500)))
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

For each upstream item, `flatMap()` subscribes to an inner Mono. That Mono schedules its delayed emission and returns without blocking the caller. Subsequent inner publishers can be subscribed to while the earlier timers are pending. The delayed results are then merged as they arrive. All three delays can overlap; completion is approximately 500ms with negligible processing overhead.

```text
Outer delayElements():
Item 1  [----500ms----] emit
Item 2                [----500ms----] emit
Item 3                              [----500ms----] emit
Time    0            500           1000          1500ms

Inner delayElement() with flatMap():
Item 1  [----500ms----] emit
Item 2  [----500ms----] emit
Item 3  [----500ms----] emit
Time    0            500ms
```

| Property | Outer `delayElements()` | `flatMap()` + inner `delayElement()` |
|---|---|---|
| Waiting blocks a thread? | No | No |
| Asynchronous emission? | Yes | Yes |
| Delays overlap in this example? | No | Yes |
| Preserves input ordering? | Yes | Not guaranteed |
| 10 items × 500ms | ~5000ms | ~500ms with sufficient concurrency |

### Why use parallel threads if the outer delay is sequential?

The default scheduler for these delay operators is `Schedulers.parallel()`. This is a shared scheduler capable of serving independent tasks across multiple reactive pipelines; it is not a dedicated thread pool created for each Flux. A sequential delayed sequence can use different scheduler threads for successive emissions, but that does not make those emissions parallel. The scheduler executes a scheduled emission when its timer becomes due. It does not dedicate a worker to fetching an item and sleeping for 500ms.

A single scheduler thread is enough for these simple delayed emissions:

```java
Flux.range(1, 3)
        .delayElements(Duration.ofMillis(500), Schedulers.single())
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

Typical output: all three items on `single-1`, at approximately 500ms, 1000ms and 1500ms. Actual thread names and timing can vary.

**Visual example — sequential emissions on different workers:**

```text
Time (ms)  0         500       1000      1500
Item 1     [.........] emit
Item 2               [.........] emit
Item 3                         [.........] emit
Worker               parallel-1 parallel-2 parallel-3
```

The worker names are illustrative, not a guaranteed assignment. Each dotted section represents pending time rather than a thread occupied by sleep. With `Schedulers.single()`, the same three emissions can all run on `single-1` with roughly the same timing.

### Can a single thread manage concurrent inner delays?

Yes. Pending timers do not occupy one thread each.

```java
Flux.range(1, 3)
        .flatMap(num -> Mono.just(num)
                .delayElement(Duration.ofMillis(500), Schedulers.single()))
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

All three timers can be scheduled in quick succession. Around 500ms later, a single scheduler worker executes the due emission tasks one at a time. The delays overlap even though execution of those tasks is not parallel. Total time is approximately 500ms plus overhead, assuming the worker is available and the callbacks are quick.

`Schedulers.single()` and `Schedulers.parallel()` belong to `reactor.core.scheduler.Schedulers`. These examples are illustrative and have not been added to the original Java class. A shared single worker can become a bottleneck if a callback performs expensive or blocking work; a shared parallel scheduler can distribute independent runnable tasks, but cannot remove an operator's ordering constraints.

**Visual example — overlapping timers on one scheduler thread:**

```text
Time (ms)  0                             ~500
Mono 1     [........ pending timer ........] ready
Mono 2     [........ pending timer ........] ready
Mono 3     [........ pending timer ........] ready

single-1   available for other work       |1|2|3|
                                           emission tasks
                                           run one at a time
```

All three timers may be pending simultaneously. One scheduler worker runs the brief due tasks serially; no worker is held for the waiting period. The emission order shown is only illustrative.

### Four independent concepts

| Concept | Meaning |
|---|---|
| Synchronous | Work proceeds in the current call before control returns, as in the immediate source examples |
| Asynchronous | Results can arrive after the initiating call returns |
| Blocking | A thread is occupied waiting for an operation |
| Non-blocking | A dedicated thread is not held while awaiting the result |
| Concurrent | Multiple operations remain in progress during overlapping periods |
| Parallel | Multiple operations execute simultaneously |

Concurrency does not require parallel execution or multiple threads. Sequential execution does not necessarily mean blocking execution. Using the parallel scheduler does not automatically make sequential emissions parallel. Reactor serializes signals to an individual subscriber, even when multiple inner publishers are active concurrently.

## Quick revision

| Concept | Remember |
|---|---|
| `subscribe()` | Establishes subscription; callbacks receive signals |
| `request(n)` | Adds demand, not a batch payload or a thread count |
| `map()` | One transformed value per successful input |
| `flatMap()` | Map to inner publishers and merge emissions |
| `concatMap()` | Sequential inner subscriptions |
| `flatMapSequential()` | Concurrent inner subscriptions with ordered output |
| `concat()` | Sequential source subscriptions |
| `merge()` | Sources can emit concurrently |
| `zip()` | Combine corresponding positions |
| `collectList()` | One list after successful completion; still lazy |
| `onErrorReturn()` | Static fallback |
| `onErrorResume()` | Fallback publisher |
| `onErrorMap()` | Error transformation via an error-producing publisher in the discussed implementation |
| `delayElements()` | Sequential delayed emissions |
| `delayElement()` inside `flatMap()` | Independent overlapping delays, no guaranteed global order |

Lazy execution, backpressure, error recovery, asynchronous execution and non-blocking execution are distinct concepts. Understand the signal flow and publisher type at each operator before choosing a recovery, scheduler or composition strategy.
