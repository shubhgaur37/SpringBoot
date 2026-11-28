# Module 19 - Learn Reactive Programming

Learning Project Reactor using `Mono`, `Flux` and small examples in Spring Boot WebFlux.

The main idea is to understand what happens when we create a reactive pipeline, subscribe to it, process its items and handle errors. We also look at how asynchronous and non-blocking execution works with threads.

## Contents

- [Running the examples](#running-the-examples)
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

## Running the examples

All examples are in `M19LearnReactiveProgrammingApplication.java`. The application implements `CommandLineRunner`.

Uncomment the method you want to run inside `run()` and comment out the other methods. Currently, `reactiveNumberProcessor()` is active.

Run the main class using IntelliJ, or run `./mvnw spring-boot:run` from the project root if the Maven wrapper is available.

The examples below explain the existing code. The additional snippets are for learning and have not been added to the Java file. All timings are approximate. For asynchronous examples, the application needs to stay running long enough to receive the results.

## 1. Mono, Flux and lazy execution

**Method: `fluxMonoIntro()`**

- `Mono<T>` can emit 0 or 1 item.
- `Flux<T>` can emit 0 to N items. It can also be infinite.

```java
Mono<String> favouriteFruit = Mono.just("MuskMelon");
favouriteFruit.subscribe((fruit) -> {
    System.out.println(fruit);
});
```

Creating a publisher and subscribing to it are two different things. Creating the publisher defines what data and operations we want. Calling `subscribe()` establishes the subscription and, in this example, requests the data.

### What does lazy execution mean?

```java
Flux<Integer> numbers = Flux.range(1, 3)
        .map(num -> num * 10);

numbers.subscribe(num -> System.out.println(num));
```

```text
Before subscribe():
    Flux.range(1, 3) -> map(num -> num * 10)
    Pipeline created. map() callback has not run.

After subscribe():
    1 -> map -> 10 -> subscriber
    2 -> map -> 20 -> subscriber
    3 -> map -> 30 -> subscriber
                     onComplete()
```

Each number moves through the pipeline one at a time in this synchronous example. Creating the pipeline does not execute the `map()` callback.

### What is a Consumer?

```java
public interface Consumer<T> {
    void accept(T t);
}
```

The lambda inside `subscribe()` is a Consumer. It accepts an emitted item and returns nothing. We call `subscribe()` once, but the Consumer is called for every item received.

### Does Mono or Flux automatically introduce multithreading?

No. `Mono.just()` and `Flux.just()` emit synchronously in our examples. Without an asynchronous boundary, the callbacks run on the subscribing thread (`main`).

In `fluxMonoIntro()`, we have five fruits and call `Thread.sleep(1000)` for each fruit inside the subscriber.

```text
main thread:
    Mango     -> sleep 1s -> print Mango
    Apple     -> sleep 1s -> print Apple
    Banana    -> sleep 1s -> print Banana
    Kiwi      -> sleep 1s -> print Kiwi
    Pineapple -> sleep 1s -> print Pineapple
    subscribe() returns after about 5 seconds
```

`Thread.sleep()` puts the executing thread into `TIMED_WAITING`. The thread cannot do other application work during that time. Wrapping this code in a Flux does not make it non-blocking.

Moving a blocking operation to another thread makes it asynchronous for the calling thread, but the worker thread is still blocked.

Compare waiting for one second:

```text
Thread.sleep(1000):
    main -> sleep for 1 second -> continue
            (main cannot do other work)

Non-blocking delay:
    main -> schedule emission -> continue with other work
    timer expires after 1 second -> scheduler thread emits item
```

The timer does not need a thread to sleep for the entire second.

### Is everything inside a reactive pipeline lazy?

Not necessarily. Java evaluates arguments before calling a method.

```java
Mono.just(fetchUser());                  // fetchUser() runs immediately
Mono.fromSupplier(() -> fetchUser());    // runs when requested
Mono.fromCallable(() -> fetchUser());    // runs when requested
```

`just()` captures the value when we create the publisher. `fromSupplier()`, `fromCallable()` and `defer()` can be used to delay work until subscription/demand.

`Callable<V>` has a method `V call() throws Exception`, so it can also perform work that throws checked exceptions. Ordinary exceptions are sent as `onError()`. A null result from `fromCallable()` or `fromSupplier()` results in an empty Mono. None of these methods automatically creates another thread.

## 2. Subscriber, Subscription and backpressure

**Method: `fluxFullSubscribe()`**

A Publisher emits items. A Subscriber receives them. A Subscription allows the Subscriber to request more items or cancel the subscription.

| Subscriber method | What it does |
|---|---|
| `onSubscribe(Subscription)` | Receives the Subscription so we can request items |
| `onNext(T)` | Receives one item |
| `onError(Throwable)` | Receives a terminal error |
| `onComplete()` | Receives successful completion |

### How does a Subscriber request items?

Suppose the Flux contains five fruits and we initially request only two.

```text
Subscriber                     Publisher
    |                              |
    |-------- subscribe() -------->|
    |<------- onSubscribe() -------|
    |-------- request(2) --------->|
    |<------- onNext(Mango) -------|
    |<------- onNext(Apple) -------|
    |                              |
    |     No more demand left      |
    |                              |
    |-------- request(3) --------->|
    |<------- onNext(Banana) ------|
    |<------- onNext(Kiwi) --------|
    |<------- onNext(Pineapple) ---|
    |<------- onComplete() --------|
```

Read from top to bottom. The Subscriber requests two items and receives two separate `onNext()` calls. It then requests the remaining three items. This is a simple example of requesting in batches, not the exact demand strategy in our code.

`onNext()` receives only one item at a time. If the type is `Flux<List<String>>`, that one item is a List. Requesting two does not mean receiving a List of two items.

Both `onError()` and `onComplete()` are terminal signals. They do not need outstanding demand. A publisher can complete even if some requested demand is unused.

### Why is backpressure required?

Suppose a publisher can produce 10,000 items per second but the subscriber can consume only 100. Without demand control or a suitable overflow strategy, unprocessed items can keep accumulating in memory. This increases memory usage and processing delay, and may eventually cause an `OutOfMemoryError`.

Backpressure allows the subscriber to tell the publisher how many additional items it can receive.

| Operation | Meaning |
|---|---|
| `request(1)` | Request 1 more item |
| `request(2)` | Request 2 more items |
| `request(100)` | Request 100 more items |
| `request(Long.MAX_VALUE)` | Unbounded demand |
| `cancel()` | Request the publisher to stop sending items |

### Understanding demand in our implementation

Our code calls `subscription.request(2)` inside `onSubscribe()` and again inside every `onNext()`.

```text
Initial request(2)       -> outstanding demand = 2
Receive Mango            -> outstanding demand = 1
Request 2 more           -> outstanding demand = 3
Receive Apple            -> outstanding demand = 2
Request 2 more           -> outstanding demand = 4
```

This is the conceptual demand count. We consume one item and request two more each time. Demand is added, not replaced. So our implementation does not process items in batches of two.

If outstanding demand becomes zero, the publisher cannot send more items to that subscriber until additional demand is requested. A thread does not have to remain blocked while waiting for demand.

The actual data source may still produce data. Depending on the source, Reactor may need to buffer items, drop them or signal an error.

### What happens when we use subscribe() without a custom Subscriber?

```java
fruits.subscribe((fruit) -> System.out.println(fruit));
```

Reactor creates a subscriber and requests `Long.MAX_VALUE` on our behalf in this example. We are not manually controlling demand.

Unbounded demand does not mean that all items are emitted simultaneously. Backpressure controls how many items can be delivered; it does not decide which thread executes the pipeline, how fast it runs, or whether it is blocking. Our custom subscriber still runs synchronously on `main`.

## 3. Lifecycle hooks

**Method: `fluxLifecycleHooks()`**

Lifecycle hooks allow us to observe signals and perform side effects, such as logging. They do not normally change the items or signals.

| Hook | Callback | When it runs |
|---|---|---|
| `doOnSubscribe()` | `Consumer<Subscription>` | When the subscription is established |
| `doOnNext()` | `Consumer<T>` | For each item passing through it |
| `doOnComplete()` | `Runnable` | When the Flux completes successfully |
| `doOnError()` | `Consumer<Throwable>` | When an upstream error reaches it |

Our `map()` throws an exception when it receives Pineapple.

```text
Source: Mango, Apple, Banana, Kiwi, Pineapple

map():
    Mango     -> doOnNext() -> Mango
    Apple     -> doOnNext() -> Apple
    Banana    -> doOnNext() -> Banana
    Kiwi      -> doOnNext() -> Kiwi
    Pineapple -> throws RuntimeException
                        |
                        v
                  doOnError() logs the error
                        |
                        v
                  Subscriber receives onError()
```

Pineapple never reaches `doOnNext()`. `doOnComplete()` is not called because the stream ends with an error.

`doOnError()` only observes the error. It does not recover from it or stop it from reaching the subscriber. Since the demo uses `.subscribe()` without an error consumer, Reactor reports `ErrorCallbackNotImplemented`.

We can handle the terminal error by providing an error consumer:

```java
.subscribe(
    (fruit) -> {},
    (throwable) -> log.error(throwable.getMessage())
);
```

This handles the error at the subscriber, but it does not restart the terminated stream. See [Error handling](#8-error-handling) for more details.

## 4. Basic operators

**Method: `fluxOperators()`**

`Flux.range(start, count)` creates consecutive numbers. `Flux.range(1, 10)` emits 1 through 10.

```java
consecutiveNumberStream = consecutiveNumberStream
        .map(num -> num * num)
        .filter((square) -> square % 2 == 0)
        .doOnNext(num -> log.info("Emitted Number From Stream: {}", num));

consecutiveNumberStream.subscribe();
```

- `map()` accepts a Function and transforms an item into another item.
- `filter()` accepts a Predicate and passes the item downstream only if the condition is true.
- `doOnNext()` accepts a Consumer and performs a side effect without changing the item.

```text
Input     map (square)     filter (even)     doOnNext
  1    ->      1       ->     false      ->  discarded
  2    ->      4       ->     true       ->  log 4
  3    ->      9       ->     false      ->  discarded
  4    ->     16       ->     true       ->  log 16
  ...
```

Final emissions: `4, 16, 36, 64, 100`.

Each item flows through the operators before the next item is processed in this synchronous example. We are not squaring the entire stream first and then filtering it. The callbacks run only after subscription, on the `main` thread here.

## 5. Map and flatMap

**Method: `flatMapLearn()`**

`map()` transforms an item into another value. If we return a Flux from `map()`, that Flux becomes the emitted value. It is not automatically subscribed to.

`flatMap()` transforms an item into an inner Publisher, subscribes to it and merges its emissions into the resulting Flux.

```java
names.flatMap(name -> Flux.<Object>just(name, name.length()))
        .doOnNext((item) -> log.info("Stream emitted item: {}", item.toString()))
        .subscribe();
```

### Outer and inner publishers

```text
Outer Flux: Alice, Bob, Charlie, Yash

             flatMap creates an inner Flux for each name
Alice   -> Flux.just("Alice", 5)   -> Alice, 5
Bob     -> Flux.just("Bob", 3)     -> Bob, 3
Charlie -> Flux.just("Charlie", 7) -> Charlie, 7
Yash    -> Flux.just("Yash", 4)    -> Yash, 4

Final Flux: Alice, 5, Bob, 3, Charlie, 7, Yash, 4
```

The outer publisher emits names. Each inner publisher emits the name and its length. `flatMap()` subscribes to the inner publishers and combines their emitted values.

We explicitly use `Flux.<Object>just()` because we have String and Integer values. Otherwise Java may infer a more complex type based on the interfaces common to both classes (an intersection type).

### Why not use map() first and then flatMap()?

We can do that as well.

```java
.map(name -> Flux.<Object>just(name, name.length()))
.flatMap(innerFlux -> innerFlux)
```

But we can combine both steps into one:

```java
.flatMap(name -> Flux.<Object>just(name, name.length()))
```

```text
map() only:
    Alice -> Flux("Alice", 5)
    Bob   -> Flux("Bob", 3)
    Result: Flux<Flux<Object>>

flatMap():
    Alice -> Flux("Alice", 5) -> Alice, 5
    Bob   -> Flux("Bob", 3)   -> Bob, 3
    Result: Flux<Object> containing Alice, 5, Bob, 3
```

`flatMap()` does both mapping and flattening, so the separate `map()` is not required in our example.

### Does flatMap() preserve ordering?

Not necessarily. It can subscribe to the next inner publisher without waiting for the current inner publisher to complete (up to its concurrency limit).

Think of customers placing orders in a restaurant. The customers are the outer publisher, each order being prepared is an inner publisher, and the waiter is `flatMap()`.

```text
All three orders start at time 0:

Time (seconds)   0       1       2       3
Alice            |-----------------------| ready
Bob              |-------| ready
Charlie          |---------------| ready

Order placed:     Alice, Bob, Charlie
Order delivered:  Bob, Charlie, Alice
```

Bob's order is ready first. The waiter does not have to wait for Alice's order before delivering Bob's.

Our actual example uses immediate `Flux.just()` publishers, so its output appears in the original order. `flatMap()` does not deliberately shuffle items and does not introduce threads by itself.

| Operator | How inner publishers are subscribed to | Preserves original order? |
|---|---|---|
| `flatMap()` | Multiple can be active together | Not guaranteed |
| `concatMap()` | One after another | Yes |
| `flatMapSequential()` | Multiple can be active together; later results may be buffered | Yes |

### What if an inner publisher has no value to emit?

Reactive Streams do not allow null emissions. We can return an empty publisher instead.

```java
.flatMap(name -> {
    if (name.equals("Bob"))
        return Flux.empty();

    return Flux.<Object>just(name, name.length());
})
```

```text
Alice   -> Alice, 5
Bob     -> onComplete() (no item)
Charlie -> Charlie, 7
Yash    -> Yash, 4

Final emissions: Alice, 5, Charlie, 7, Yash, 4
```

`Flux.empty()` and `Mono.empty()` emit no items. Returning null instead of a Publisher from `flatMap()` results in a `NullPointerException`.

`Flux.flatMap()` can produce zero, one or multiple output items per input. `Mono.flatMap()` returns a Mono, which can emit at most one item.

### Java Streams vs Reactive Streams

Both support lazy mapping and flattening. Java Stream's `flatMap()` consumes inner Java streams, whereas Reactor's `flatMap()` subscribes to inner publishers.

Java Streams execute when we call a terminal operation. Reactive Streams execute on subscription and demand. Java Streams do not have the Reactive Streams `request(n)` protocol. A Java Stream instance cannot be consumed twice, whereas the `Flux.just()` publishers in our examples support multiple subscriptions.

## 6. Concat and merge

**Method: `concatAndMerge()`**

`concat()` subscribes to publishers one after another. It subscribes to the next publisher only after the previous one completes successfully.

`merge()` can subscribe to multiple publishers without waiting for the previous publisher to complete. It combines items as they become available.

```text
names:   Alice, Bob
movies:  Interstellar, Ramayana

concat(names, movies):
    Alice -> Bob -> Interstellar -> Ramayana

merge(names, movies), one possible result:
    Alice -> Interstellar -> Bob -> Ramayana
```

Merge preserves order within each individual source, but not necessarily across sources. Since our initial sources emit immediately and synchronously, merge may look like concat.

| Method | Meaning |
|---|---|
| `Flux.concat(names, movies)` | All names, then all movies |
| `movies.concatWith(names)` | All movies, then all names |
| `Flux.merge(names, movies)` | Merge both sources |
| `movies.mergeWith(names)` | Merge both sources |

The publishers do not need the same number of items. If the first publisher in concat never completes, the next one will not be subscribed to. Neither concat nor merge automatically creates additional threads.

### Introducing a delay

In our code, we have five names with a delay of 300ms each and four movies with a delay of 500ms each.

```java
names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh")
        .delayElements(Duration.ofMillis(300));

movies = Flux.just("Interstellar", "Ramayana", "Avengers:Infinity War", "Thor: Love and Thunder")
        .delayElements(Duration.ofMillis(500));
```

**Using `movies.concatWith(names)`**

```text
Time (ms)   0         1000      2000      3000   3500
Movies      |-------------------|
Names                           |--------------|
                                ^
                        names subscribed here

Total time: 2000 + 1500 = 3500ms
```

The movies finish at about 2000ms. Only then are the names subscribed to. They take another 1500ms.

**Using `names.mergeWith(movies)`**

```text
Time (ms)   0         1000  1500 2000
Names       |----------------|
Movies      |---------------------|

Total time: about 2000ms (time taken by the slower source)
```

Both publishers can start together. Names can finish at 1500ms while movies finish at 2000ms. Their emissions can interleave. The lines show how long each publisher is active, not how long a thread is blocked.

`delayElements()` introduces asynchronous, non-blocking delays using the parallel scheduler by default. The delayed concat example is commented out in our code. If both examples run, the asynchronous logs may interleave because `subscribe()` can return before completion.

### Can we subscribe to the same Flux twice?

```java
movies.concatWith(movies).subscribe();
```

Yes, for this `Flux.just()` source. Concat subscribes to it twice, so all movies are emitted twice. Each subscription has its own state and demand. Merely assembling `movies.concatWith(movies)` does not emit anything.

Not every Flux is reusable. For example, a unicast source or a Flux created from a single Java Stream instance can have subscription restrictions.

## 7. Zip

**Method: `zipDemoCombinedOutput()`**

```java
Flux<String> names = Flux.just("Alice", "Bob", "Charlie");
Flux<Integer> scores = Flux.just(85, 92, 78, 53);

names.zipWith(scores)
        .map((combined_items_tuple) -> combined_items_tuple.getT1()
                + " scored " + combined_items_tuple.getT2())
        .subscribe((item) -> System.out.println(item));
```

`zipWith()` combines items based on their position. It returns a `Flux<Tuple2<String, Integer>>`. `getT1()` returns the name and `getT2()` returns the score.

```text
Position        1            2            3           4
Names          Alice        Bob          Charlie      --
                 |            |             |
Scores          85           92            78         53
                 |            |             |
zipWith()    (Alice,85)    (Bob,92)    (Charlie,78)   no pair
```

Output:

```text
Alice scored 85
Bob scored 92
Charlie scored 78
```

Zip needs an item from both publishers before emitting a pair. The number of pairs depends on the shorter publisher. Score 53 is not paired because there is no fourth name.

The publishers can have different types and lengths. Zip preserves positional pairing even when emissions are asynchronous. It does not introduce multithreading by itself. We can also use `Flux.zip(names, scores)`, which supports more than two publishers.

## 8. Error handling

**Method: `errorHandling()`**

Both `onError()` and `onComplete()` terminate a sequence. Once a sequence fails, it cannot continue from the point of failure within the same upstream subscription.

In our example:

```text
Alice -> Bob -> Charlie -> Yash -> Shubh
          |
          v
    map() throws RuntimeException

Upstream result: Alice -> onError()
```

Charlie, Yash and Shubh are not processed in that failed sequence. Each of our three examples is a new subscription, so each starts again from Alice.

### onErrorReturn()

```java
.onErrorReturn("Default Value")
```

Provides a static fallback value when an error occurs.

```text
Upstream:   Alice -> ERROR
Downstream: Alice -> Default Value -> onComplete()
```

It does not just replace Bob and continue with Charlie. The original sequence terminates, and the downstream sequence recovers using the fallback value.

### onErrorResume()

```java
.onErrorResume((throwable) -> {
    log.error("Error: {}", throwable.getMessage());
    return Flux.just("Cuty", "Krishna", "Sagar");
})
```

Accepts a function that receives a Throwable and returns a fallback Publisher. Reactor subscribes to the fallback publisher when an upstream error occurs.

```text
Original Flux: Alice -> ERROR
                           |
                           v
Fallback Flux:           Cuty -> Krishna -> Sagar -> onComplete()

Subscriber: Alice -> Cuty -> Krishna -> Sagar -> onComplete()
```

The fallback can emit zero, one or multiple items for a Flux. It can also be a Mono.

If the fallback publisher fails, its error is propagated downstream. The same `onErrorResume()` does not handle errors from its own fallback again. We can add another recovery operator after it:

```java
.onErrorResume(throwable -> fallbackPublisher)
.onErrorReturn("Default Value")
```

For example, if the fallback emits Cuty and then fails, the subscriber receives Alice, Cuty, Default Value and successful completion.

#### Understanding the Function interface

```java
public interface Function<T, R> {
    R apply(T t);
}
```

`T` is the input type, and `R` is the return type. A Function accepts a value of type T and returns a value of type R.

#### Internal implementation of Flux.onErrorResume()

```java
public final Flux<T> onErrorResume(
        Function<? super Throwable, ? extends Publisher<? extends T>> fallback) {
    return onAssembly(new FluxOnErrorResume(this, fallback));
}
```

A simpler way of reading the function type is `Function<Throwable, Publisher<T>>`.

- `? super Throwable`: the input type can be Throwable or a parent type such as Object. The function must be able to accept a Throwable.
- `? extends Publisher<? extends T>`: the function returns a Publisher that emits T or a subtype of T. Both Flux and Mono implement Publisher.
- `this`: the upstream publisher on which we call `onErrorResume()`.
- `FluxOnErrorResume`: a new publisher that stores the upstream and fallback function.
- `onAssembly()`: an internal Reactor method for assembly-time hooks, instrumentation and debugging. It does not subscribe or execute the fallback.

When an error arrives, Reactor effectively does this:

```java
Publisher<? extends T> fallbackPublisher = fallback.apply(throwable);
```

Reactor then subscribes to `fallbackPublisher`. The function is called when the error occurs, not while assembling the pipeline.

### onErrorMap()

```java
.onErrorMap((throwable) -> {
    return new NameException("Name:" + throwable.getMessage());
})
```

Transforms the original exception into another exception. It does not recover from the error.

#### Internal implementation of Flux.onErrorMap()

The Reactor implementation discussed in our example uses `onErrorResume()` internally:

```java
public final Flux<T> onErrorMap(
        Function<? super Throwable, ? extends Throwable> mapper) {
    return onErrorResume(e -> Mono.error(mapper.apply(e)));
}
```

Here the function receives a Throwable and returns another Throwable. It does not return a Publisher directly. Reactor uses the returned exception to create a `Mono.error()`.

```text
map() throws RuntimeException("Bob throws error")
    |
    v
onErrorMap() receives the RuntimeException
    |
    v
mapper.apply(e) returns new NameException("Name:Bob throws error")
    |
    v
Mono.error(NameException) creates a fallback publisher
    |
    v
onErrorResume() subscribes to that Mono
    |
    v
Subscriber receives onError(NameException)
```

**There is a fallback publisher in onErrorMap().** However, it emits an error signal instead of a value. That is why the downstream sequence still terminates with an error unless we recover further downstream.

| Fallback publisher | Signals |
|---|---|
| `Flux.just(...)` | `onNext()` for each item, then `onComplete()` |
| `Mono.empty()` | Only `onComplete()` |
| `Mono.error(...)` | Only `onError()` |

We can still recover from the transformed exception:

```java
.onErrorMap(e -> new NameException(e.getMessage()))
.onErrorReturn("Default Value")
```

#### Returning vs throwing an exception

```java
return new NameException("Error"); // Creates and returns an exception object
throw new NameException("Error");  // Throws an exception (illustrative only)
```

Our `NameException` extends `Exception`, so it is a checked exception. `Function.apply()` does not declare checked exceptions. Throwing a checked exception directly from the lambda without handling it will not compile, but returning the exception object is valid.

Java captures the stack trace when the exception object is created by default. This is why our stack trace points to the `return new NameException(...)` line. It does not mean the return is unreachable.

Our custom exception constructor only accepts a message; it does not explicitly attach the original RuntimeException as the cause.

### Why do we get ErrorCallbackNotImplemented?

When we tested `onErrorMap()` without an error consumer, the logs included:

```text
Operator called default onErrorDropped
reactor.core.Exceptions$ErrorCallbackNotImplemented: ...NameException: Name:Bob throws error
```

Our stack trace also contained the mapper lambda, `Flux.lambda$onErrorMap$0` and `FluxOnErrorResume$ResumeSubscriber.onError`. This shows how the mapper was invoked through the internal error-resume mechanism.

The exception was transformed successfully, but the subscriber did not have a callback to handle the final error. Reactor wraps that error in `ErrorCallbackNotImplemented` and reports it through its default error reporting. `onErrorDropped` can also be reported for other reasons.

Our current code provides an error consumer:

```java
.subscribe(
    name -> log.info("Name is: {}", name),
    throwable -> log.error("Error: {}", throwable.getMessage())
);
```

Expected logs:

```text
Name is: Alice
Error: Name:Bob throws error
```

The error consumer handles the terminal error but does not recover or restart the sequence.

### Why can't we just use a traditional try-catch?

Traditional exception handling is stack-based. Reactive error handling is signal-based.

```java
try {
    names.map((name) -> {
        if (name.equals("Bob"))
            throw new RuntimeException("Bob throws error");
        return name;
    });
} catch (Exception e) {
    log.error("Error: {}", e.getMessage());
}
```

The above code only assembles a pipeline. The map callback has not been executed yet. Even if we put `subscribe()` inside the try block, Reactor normally converts operator exceptions into an `onError()` signal rather than throwing them back to the caller.

For asynchronous work, the callback can also run on another thread after the try block has finished. A try-catch on the calling thread cannot catch exceptions on another thread's stack.

We can still use try-catch for exceptions thrown directly while assembling a pipeline or for imperative operations inside a callback. It is not a replacement for reactive error handling.

### Comparing error handling operators

```text
Same upstream result: Alice -> ERROR

onErrorReturn(): Alice -> Default Value -> onComplete()
onErrorResume(): Alice -> Cuty -> Krishna -> Sagar -> onComplete()
onErrorMap():    Alice -> onError(NameException)
onErrorComplete(): Alice -> onComplete()
```

| Operator | Purpose | Recovery? |
|---|---|---|
| `doOnError()` | Observe/log error | No |
| `onErrorReturn()` | Return static fallback value | Yes |
| `onErrorResume()` | Switch to fallback publisher | If fallback succeeds |
| `onErrorMap()` | Transform exception | No |
| `onErrorComplete()` | Turn an error into successful completion | Yes |
| Error consumer in subscribe | Handle final error | No |

Error handling operators handle errors from upstream, not downstream. Their functions run when an error reaches them. They do not automatically introduce multithreading.

## 9. Reactive number processor

**Method: `reactiveNumberProcessor()`**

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

### Understanding the complete pipeline

One possible successful execution:

```text
Flux.range(1, 20)    : 1, 2, 3, 4, ... , 20
filter()            : 2, 4, 6, 8, ... , 20
map()               : 20, 40, 60, 80, ... , 200
flatMap()           : 20, 60, 40, 80, ... , 200 (possible order)
skip(2)             : 40, 80, 100, 120, 140, 160, 180, 200
 doOnNext()         : logs each of these 8 numbers
 doOnComplete()     : logs completion
collectList()       : [40, 80, 100, 120, 140, 160, 180, 200]
onErrorReturn()     : not used (no error)
subscribe()         : prints final list
```

These rows show the values at each stage, not separate batches of execution. `flatMap()` creates ten inner Monos with a 500ms delay and merges their emissions. The order shown is only one possibility. `skip(2)` skips the first two numbers that arrive from `flatMap()`, which need not be 20 and 40. Eight numbers remain.

### Understanding collectList()

```java
public final Mono<List<T>> collectList()
```

```text
Flux<Integer>                   Mono<List<Integer>>
60 -> 80 -> 100 -> complete  -> [60, 80, 100] -> complete
                  collectList()
```

`collectList()` stores the emitted items and returns a single List only when the upstream completes successfully. An empty Flux results in an empty List. If upstream fails, the partial list is discarded and an error is sent downstream.

Unlike Java Stream's `collect()`, Reactor's `collectList()` does not trigger execution. It returns another publisher. We still need to subscribe to it. It stores all items in memory, so we need to be careful with large or infinite streams.

### Why is onErrorReturn(List.of(999)) placed after collectList()?

Before `collectList()`, the publisher is a `Flux<Integer>`. The fallback must be an Integer, such as `999`. After `collectList()`, the publisher is a `Mono<List<Integer>>`. The fallback must be a List, such as `List.of(999)`.

The placement also changes the result. Suppose 60 and 80 are emitted and then an error occurs.

**Before collectList():**

```text
60 -> 80 -> ERROR
        |
        v
onErrorReturn(999): 60 -> 80 -> 999 -> onComplete()
        |
        v
collectList(): [60, 80, 999]
```

The previously emitted numbers are retained because the Flux recovers before collection completes.

**After collectList():**

```text
60 -> 80 -> ERROR
        |
        v
collectList(): discards partial list [60, 80] -> onError()
        |
        v
onErrorReturn(List.of(999)): [999] -> onComplete()
```

We want the entire result to be replaced with `[999]` if any upstream error occurs. That is why the fallback is placed after `collectList()` in our code. There is no intentionally failing number in the current homework example.

### Lifecycle hooks and final output

The position of a hook matters. Our `doOnNext()` is after `skip(2)`, so it logs only the remaining numbers. Our `doOnError()` and `doOnComplete()` are before the recovery operator. If an upstream error occurs, `doOnError()` logs it and `doOnComplete()` does not run, even if the final Mono recovers and emits `[999]`.

To observe successful completion of the final Mono (including recovery), we could use a Mono-level success hook after `onErrorReturn()`. This is not part of the current code.

The pipeline is lazy. `subscribe()` triggers execution and can return before the asynchronous work completes. The subscriber Consumer receives the final List after collection or recovery. Calling `subscribe()` without a Consumer would not print the List.

## 10. Delays, schedulers and threads

This section explains why we use `flatMap()` with a delay inside the inner publisher, and why multiple threads are not required just to wait for a delay.

### Does flatMap() introduce asynchronous execution?

No. Consider:

```java
Flux.range(1, 3)
        .flatMap(num -> Mono.just(num))
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

```text
Number: 1 Thread: main
Number: 2 Thread: main
Number: 3 Thread: main
```

The inner Monos emit immediately on the main thread. `flatMap()` only creates, subscribes to and merges inner publishers. It does not schedule their execution on different threads by itself.

### delayElements() in the outer pipeline

```java
Flux.range(1, 3)
        .delayElements(Duration.ofMillis(500))
        .subscribe(num -> log.info("Number: {}", num));
```

```text
Time (ms)  0         500       1000      1500
Item 1     |-- wait --| emit 1
Item 2                |-- wait --| emit 2
Item 3                           |-- wait --| emit 3
```

| Approximate time | What happens |
|---|---|
| 0ms | Schedule the first delayed emission |
| 500ms | Emit 1; next delay begins |
| 1000ms | Emit 2; next delay begins |
| 1500ms | Emit 3 and complete |

Each item is delayed sequentially. Total time for three items is about 1500ms. The wait is non-blocking; the thread is not sleeping for 500ms each time.

### delayElement() inside flatMap()

```java
Flux.range(1, 3)
        .flatMap(num -> Mono.just(num).delayElement(Duration.ofMillis(500)))
        .subscribe(num -> log.info("Number: {}", num));
```

```text
Time (ms)  0         500
Mono 1     |-- wait --| emit 1
Mono 2     |-- wait --| emit 2
Mono 3     |-- wait --| emit 3
```

What happens internally?

1. The outer Flux emits 1. `flatMap()` subscribes to its inner Mono, which schedules an emission for 500ms later.
2. Since the delay does not block the main thread, the outer Flux can emit 2. Its inner Mono also schedules an emission for 500ms later.
3. The same happens for 3. All three timers can now be waiting at the same time.
4. Around 500ms later, the inner Monos emit their values and `flatMap()` merges them downstream. The order of values is not guaranteed.

Total time is about 500ms rather than 1500ms. **The asynchronous delay comes from `delayElement()`, not `flatMap()` itself.** `flatMap()` allows the inner publishers to remain active together.

| Property | Outer delayElements() | flatMap() with inner delayElement() |
|---|---|---|
| Non-blocking delay | Yes | Yes |
| Asynchronous emissions | Yes | Yes |
| Delays overlap | No | Yes |
| Original order preserved | Yes | Not guaranteed |
| 10 items, 500ms each | ~5000ms | ~500ms (with sufficient concurrency) |

### If outer delays are sequential, why do we need parallel threads?

We do not need multiple threads for this simple example. The reason we see different threads is that `delayElements()` uses Reactor's shared `Schedulers.parallel()` scheduler by default.

One possible output:

```text
Time        Item    Thread
500ms       1       parallel-1
1000ms      2       parallel-2
1500ms      3       parallel-3
```

Different threads may execute each emission, but the items are still emitted one after another. The threads are not fetching an item and sleeping for 500ms. Reactor schedules the emission for a later time, and a scheduler thread executes the task when it is due. In between, those threads are available for other tasks.

The parallel scheduler is shared by multiple reactive pipelines. Having multiple workers helps it execute independent tasks, but it does not make a sequential pipeline parallel.

### Can we use a single scheduler thread instead?

Yes. We can specify the scheduler explicitly (`reactor.core.scheduler.Schedulers`).

```java
Flux.range(1, 3)
        .delayElements(Duration.ofMillis(500), Schedulers.single())
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

Typical output:

```text
Time        Item    Thread
500ms       1       single-1
1000ms      2       single-1
1500ms      3       single-1
```

The same thread executes each emission. Total time is still about 1500ms. The delays are sequential, regardless of whether we use a single or parallel scheduler.

### Can one thread handle multiple concurrent inner delays?

Yes. This is where non-blocking execution is useful.

```java
Flux.range(1, 3)
        .flatMap(num -> Mono.just(num)
                .delayElement(Duration.ofMillis(500), Schedulers.single()))
        .subscribe(num -> log.info("Number: {} Thread: {}",
                num, Thread.currentThread().getName()));
```

```text
Time        What happens
0ms         Schedule timer for Mono 1
0ms         Schedule timer for Mono 2
0ms         Schedule timer for Mono 3
0-500ms     Timers are waiting; single-1 is free for other work
~500ms      single-1 emits 1, then 2, then 3 (one possible order)
```

```text
Timers:       0ms                      500ms
Mono 1        |........................| ready
Mono 2        |........................| ready
Mono 3        |........................| ready

single-1      available for other work | emit 1 | emit 2 | emit 3 |
```

The dots represent pending timers, not threads sleeping. Once the timers become due, the single scheduler thread executes the emission tasks one at a time. All three waits overlap even though the tasks are not executed in parallel.

Total time is still about 500ms if the worker is available and the callbacks are quick. Blocking or expensive work on that single thread would delay the other tasks. Thread names, ordering and timings are illustrative, not guaranteed.

### Key difference between these concepts

| Concept | Meaning |
|---|---|
| Synchronous | Work happens in the current call before control returns |
| Asynchronous | The result can arrive after the initiating call returns |
| Blocking | A thread is occupied while waiting |
| Non-blocking | A thread is not occupied for the duration of the wait |
| Concurrent | Multiple operations are in progress during overlapping periods |
| Parallel | Multiple operations execute at the same time |

Concurrency does not require multiple threads. Sequential execution does not necessarily mean blocking execution. Reactor also ensures that signals to an individual subscriber are delivered serially, even when multiple inner publishers are active.

## Quick revision

| Concept | What to remember |
|---|---|
| `subscribe()` | Establishes a subscription |
| `request(n)` | Requests n additional items |
| `map()` | Transforms an item into another item |
| `filter()` | Passes an item only if the condition is true |
| `flatMap()` | Creates inner publishers and merges their emissions |
| `concatMap()` | Subscribes to inner publishers sequentially |
| `flatMapSequential()` | Allows overlapping inner subscriptions but preserves order |
| `concat()` | Subscribes to sources one after another |
| `merge()` | Combines emissions from sources as they become available |
| `zip()` | Combines items based on position |
| `collectList()` | Collects all items into one List after successful completion |
| `onErrorReturn()` | Static fallback value |
| `onErrorResume()` | Fallback publisher |
| `onErrorMap()` | Transforms an exception, does not recover |
| `delayElements()` | Sequential non-blocking delays |
| Inner `delayElement()` with `flatMap()` | Allows delays to overlap without requiring a thread per delay |

Reactive programming does not automatically mean asynchronous, non-blocking or multithreaded execution. We need to understand what each operator does and what kind of publisher we are working with.
