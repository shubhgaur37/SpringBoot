package com.Module19.M19_LearnReactiveProgramming;

import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

@SpringBootApplication
@Slf4j
public class M19LearnReactiveProgrammingApplication implements CommandLineRunner {

	public static void main(String[] args) {
		SpringApplication.run(M19LearnReactiveProgrammingApplication.class, args);
	}

	@Override
	public void run(String... args) throws Exception {
//		fluxMonoIntro();
//		fluxFullSubscribe();
//		fluxLifecycleHooks();

		/** Operators : Uncomment to run */
//		fluxOperators();
//		flatMapLearn();
//		concatAndMerge();
//		zipDemoCombinedOutput();
//		errorHandling();
		reactiveNumberProcessor();
	}

	private void reactiveNumberProcessor() {

		Mono<List<Integer>> collectNumbersPipeline = Flux.range(1, 20)

				// Filters the upstream emissions to retain only even numbers.
				.filter(num -> num % 2 == 0)

				// Transforms each emitted number by multiplying it by 10.
				.map(num -> num * 10)

				// Creates an inner Mono for each number with a non-blocking
				// delay of 500 milliseconds.
				//
				// Unlike delayElements() in the main pipeline, where items
				// are delayed sequentially, flatMap() allows multiple inner
				// publishers to remain active concurrently.
				//
				// The asynchronous behaviour comes from delayElement(),
				// not from flatMap() itself.
				//
				// flatMap() merges the emissions from the inner publishers
				// without guaranteeing their original ordering.
				.flatMap(num -> Mono.just(num).delayElement(Duration.ofMillis(500)))

				// Skips the first two downstream emissions.
				// Due to flatMap(), these are not necessarily 20 and 40.
				.skip(2)

				// Lifecycle hook invoked when the pipeline is subscribed to.
				.doOnSubscribe((subscription) -> {
					log.info("Subscribed to Number Stream");
				})

				// Observes each emitted number after the skip() operation.
				.doOnNext((num) -> {
					log.info("----Do On Next----");
					System.out.println("Emitted Number:" + num);
				})

				// Invoked upon successful completion of the upstream sequence.
				.doOnComplete(() -> log.info("----Stream Completed----"))

				// Observes and logs upstream errors without recovering from them.
				.doOnError((throwable -> log.error("Error occurred: {}", throwable.getMessage())))

				// Collects all upstream emissions into a List and emits it
				// only after successful upstream completion.
				//
				// Transforms Flux<Integer> into Mono<List<Integer>>.
				.collectList()

				// Placed after collectList() because the fallback value must
				// match the type emitted by the publisher: List<Integer>.
				//
				// If an upstream error occurs, the partially collected list
				// is discarded and the fallback list [999] is emitted,
				// followed by successful completion.
				.onErrorReturn(List.of(999));

		// Triggers pipeline execution and consumes the final emitted List.
		collectNumbersPipeline.subscribe(
				collectedNumbers -> log.info("Final List: {}", collectedNumbers)
		);


		/*
		 * KEY LEARNINGS:
		 *
		 * 1. UNDERSTANDING flatMap() AND ASYNCHRONOUS EXECUTION:
		 *
		 *    flatMap() does not introduce asynchronous execution or
		 *    create additional threads by itself.
		 *
		 *    Example:
		 *
		 *    .flatMap(num -> Mono.just(num))
		 *
		 *    With a synchronous upstream publisher, the above operation
		 *    executes synchronously on the calling thread.
		 *
		 *    However:
		 *
		 *    .flatMap(num -> Mono.just(num)
		 *                       .delayElement(Duration.ofMillis(500)))
		 *
		 *    Each inner publisher schedules its emission after 500ms
		 *    using Reactor's parallel scheduler by default.
		 *
		 *    Since the delay is non-blocking, flatMap() can subscribe
		 *    to subsequent inner publishers without waiting for the
		 *    previous inner publisher to complete.
		 *
		 *    Therefore, multiple inner publishers can remain active
		 *    concurrently, and their emissions are merged downstream.
		 *
		 *
		 * 2. delayElements() VS flatMap() WITH delayElement():
		 *
		 *    .delayElements(Duration.ofMillis(500))
		 *
		 *    - Introduces a sequential, non-blocking delay between emissions.
		 *    - Preserves the original ordering of items.
		 *    - Approximate execution time for 10 items: 5000ms.
		 *
		 *    .flatMap(num -> Mono.just(num)
		 *                       .delayElement(Duration.ofMillis(500)))
		 *
		 *    - Introduces an independent delay for each inner publisher.
		 *    - Allows multiple delays to overlap concurrently.
		 *    - Does not guarantee the original ordering of items.
		 *    - Approximate execution time for 10 items: 500ms.
		 *
		 *    These timings assume sufficient concurrency and exclude
		 *    scheduling and processing overhead.
		 *
		 *    Both approaches are non-blocking.
		 *    Sequential execution does not necessarily mean blocking execution.
		 *
		 *
		 * 3. ORDERING AND skip():
		 *
		 *    skip(2) ignores the first two items emitted by its
		 *    immediate upstream publisher.
		 *
		 *    Since flatMap() does not guarantee ordering, the skipped
		 *    numbers are not necessarily 20 and 40.
		 *
		 *    flatMap()           : Concurrent, ordering not guaranteed.
		 *    concatMap()         : Sequential, ordering preserved.
		 *    flatMapSequential() : Concurrent, ordering preserved.
		 *
		 *    flatMapSequential() can be used when concurrent inner
		 *    execution and original emission ordering are both required.
		 *
		 *
		 * 4. UNDERSTANDING collectList():
		 *
		 *    Method signature:
		 *
		 *    public final Mono<List<T>> collectList()
		 *
		 *    collectList() accumulates all upstream emissions into a List.
		 *
		 *    Flux<Integer> -> Mono<List<Integer>>
		 *
		 *    Unlike Java Stream's collect(), collectList() does not
		 *    trigger pipeline execution. It returns another publisher
		 *    that requires subscription.
		 *
		 *    The resulting Mono emits:
		 *
		 *    - A populated List if upstream emits items and completes.
		 *    - An empty List if upstream completes without emitting items.
		 *    - An onError() signal if upstream encounters an error.
		 *
		 *    In case of an error, the partially accumulated list
		 *    is discarded rather than emitted.
		 *
		 *    collectList() stores all received items in memory.
		 *    Therefore, it should be used carefully with large or
		 *    infinite publishers.
		 *
		 *
		 * 5. PLACEMENT OF onErrorReturn():
		 *
		 *    Before collectList():
		 *
		 *    Publisher type : Flux<Integer>
		 *    Valid fallback : .onErrorReturn(999)
		 *
		 *    After collectList():
		 *
		 *    Publisher type : Mono<List<Integer>>
		 *    Valid fallback : .onErrorReturn(List.of(999))
		 *
		 *    Placement also changes the recovery behaviour.
		 *
		 *    Suppose the pipeline emits 60 and 80 before failing.
		 *
		 *    .onErrorReturn(999)
		 *    .collectList()
		 *
		 *    Final List: [60, 80, 999]
		 *
		 *    .collectList()
		 *    .onErrorReturn(List.of(999))
		 *
		 *    Final List: [999]
		 *
		 *    In the second case, the partially collected list is
		 *    discarded and replaced entirely by the fallback list.
		 *
		 *
		 * 6. LIFECYCLE HOOKS AND OPERATOR PLACEMENT:
		 *
		 *    doOnSubscribe() : Observes subscription.
		 *    doOnNext()      : Observes each upstream emission.
		 *    doOnComplete()  : Observes successful upstream completion.
		 *    doOnError()     : Observes upstream errors without recovery.
		 *
		 *    Lifecycle hooks observe signals at their respective
		 *    positions within the pipeline.
		 *
		 *    Since doOnNext() is placed after skip(2), it observes
		 *    only the remaining eight numbers.
		 *
		 *    Since doOnError() is placed before onErrorReturn(),
		 *    it observes the original upstream error before recovery.
		 *
		 *    Similarly, doOnComplete() before collectList() does not
		 *    execute if the upstream sequence fails, even if a
		 *    downstream onErrorReturn() successfully recovers.
		 *
		 *
		 * 7. LAZY EXECUTION:
		 *
		 *    The entire pipeline is assembled when collectNumbersPipeline
		 *    is initialized.
		 *
		 *    Processing begins only when subscribe() is invoked.
		 *
		 *    Since delayElement() introduces asynchronous execution,
		 *    subscribe() can return before the pipeline completes.
		 *
		 *    The subscriber receives the final List only after
		 *    successful collection or error recovery.
		 */
	}

	private void zipDemoCombinedOutput() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie");
		Flux<Integer> scores = Flux.just(85, 92, 78, 53);

		// Assembling the reactive pipeline (lazy execution).

		// zipWith() combines corresponding items from two publishers
		// based on their position and returns a Flux<Tuple2<String, Integer>>.
		//
		// Both publishers must emit an item before a combined item
		// can be emitted downstream.
		//
		// The resulting stream completes when no more pairs can be formed.
		// Since names contains only 3 items, the score 53 is not included.
		names.zipWith(scores)

				// getT1() returns the item from the first publisher (names).
				// getT2() returns the item from the second publisher (scores).
				// map() transforms each Tuple2 into a formatted String.
				.map((combined_items_tuple) -> combined_items_tuple.getT1()
						+ " scored " + combined_items_tuple.getT2())

				// Triggers pipeline execution with unbounded demand.
				.subscribe((item) -> System.out.println(item));

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. zipWith() combines corresponding items from two publishers,
		 *    unlike concatWith() and mergeWith(), which combine individual
		 *    emissions into a single stream.
		 *
		 * 2. The publishers can contain different data types.
		 *    Here, String and Integer are combined into a Tuple2.
		 *
		 * 3. The publishers do not need to contain an equal number of items.
		 *    The number of combined emissions is limited by the publisher
		 *    containing the fewest items.
		 *
		 * 4. zipWith() preserves positional ordering even when publishers
		 *    emit asynchronously.
		 *
		 * 5. zipWith() does not automatically introduce multithreading
		 *    or asynchronous execution.
		 *
		 * 6. Similar to zipWith(), Flux.zip() can also be used:
		 *
		 *    Flux.zip(names, scores)
		 *
		 *    Flux.zip() also supports combining more than two publishers.
		 */
	}

	private void fluxMonoIntro() {

		// Mono represents a publisher that can emit either 0 or 1 item.
		// Mono.just() creates a publisher using an already available value.
		Mono<String> favouriteFruit = Mono.just("MuskMelon");

		log.info("Subscribing Mono using Thread: {}", Thread.currentThread().getName());

		// Calling subscribe() establishes a subscription with the publisher.
		// The lambda passed to subscribe() is a Consumer that accepts the
		// emitted item, performs an operation on it and returns nothing (void).
		//
		// Since Mono.just() is a synchronous publisher and no scheduler
		// has been introduced, the consumer executes on the calling thread (main).
		favouriteFruit.subscribe((fruit) -> {
			log.info("Mono Subscribe called using Thread:{}", Thread.currentThread().getName());
			System.out.println("Favourite Fruit: " + fruit + " called using Thread: " + Thread.currentThread().getName());
		});

		// Since the above subscription is synchronous, the main thread
		// reaches this statement only after the Mono subscription completes.
		log.info("Subscribing Flux using Thread: {}", Thread.currentThread().getName());

		// Flux represents a publisher that can emit 0 to N items.
		// Flux.just() creates a publisher using the provided values.
		// Creating the Flux does not start emitting items to a subscriber.
		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Record the start time to understand whether the subscription
		// blocks the progress of the calling thread.
		long start = System.currentTimeMillis();

		fruits
				// doOnSubscribe() accepts a Consumer<Subscription>.
				// This callback executes when a subscription is established.
				// It executes once per subscription and not once per emitted item.
				.doOnSubscribe((subscription) -> {
					log.info("Flux Subscribe called using Thread: {}",
							Thread.currentThread().getName());
				})

				// The subscribe() method is called only once, but the Consumer
				// passed to it executes once for every item emitted by the Flux.
				//
				// Internally, whenever the publisher sends an onNext() signal,
				// Reactor invokes the accept() method of the Consumer with
				// the emitted item.
				//
				// Since Flux.just() is synchronous and no scheduler has been
				// introduced, all the items are consumed using the main thread.
				.subscribe((fruit) -> {
					try {
						// Simulate a blocking operation that takes 1 second
						// to complete for each emitted item.
						//
						// Thread.sleep() puts the executing thread into the
						// TIMED_WAITING state. During this time, the thread
						// cannot execute any other application code.
						//
						// Since the consumer executes synchronously, the next
						// item cannot be delivered until the current consumer
						// invocation completes.
						Thread.sleep(1000);
					} catch (InterruptedException e) {
						throw new RuntimeException(e);
					}

					System.out.println("Fruit: " + fruit +
							" called using Thread: " + Thread.currentThread().getName());
				});

		// Since there are 5 items and processing each item takes approximately
		// 1 second, the main thread remains occupied for approximately 5 seconds.
		//
		// The subscribe() method returns only after all the items have been
		// consumed and the synchronous stream has completed.
		// Therefore, the main thread reaches this statement after ~5000 ms.
		log.info("Total Time Taken: {} ms", System.currentTimeMillis() - start);

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. Mono and Flux are publishers that represent reactive streams.
		 *
		 * 2. Creating a publisher and subscribing to a publisher are two
		 *    different operations.
		 *
		 * 3. Using Mono or Flux does not automatically make the execution
		 *    asynchronous, non-blocking or multithreaded.
		 *
		 * 4. By default, synchronous publishers such as Mono.just() and
		 *    Flux.just() execute on the subscribing thread unless an
		 *    asynchronous boundary is introduced.
		 *
		 * 5. In the current implementation, the main thread cannot proceed
		 *    to the Flux subscription until the Mono subscription completes.
		 *    Similarly, it cannot proceed beyond the Flux subscription
		 *    until all the fruits have been consumed.
		 *
		 * 6. Introducing a blocking operation such as Thread.sleep()
		 *    inside a reactive pipeline does not make that operation
		 *    non-blocking. It still blocks the executing thread.
		 *
		 * 7. Asynchronous execution and non-blocking execution are different.
		 *    Offloading a blocking operation to another thread makes the
		 *    execution asynchronous for the calling thread, but the worker
		 *    thread still remains blocked.
		 *
		 * 8. The objective of non-blocking execution is to avoid keeping
		 *    a thread occupied unnecessarily while waiting for an operation
		 *    to complete.
		 */
	}

	private void fluxFullSubscribe() {

		// Flux is a publisher that can emit 0 to N items.
		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Instead of passing a Consumer to subscribe(), we are providing
		// our own implementation of the Subscriber interface.
		//
		// This allows us to manually control how many items we want to
		// receive from the publisher and when to request additional items.
		fruits.subscribe(
				new Subscriber<>() {

					// Subscription represents the connection between
					// the publisher and the subscriber.
					//
					// It allows the subscriber to request additional items
					// from the publisher or cancel the subscription.
					private Subscription subscription;

					// Called once when the subscription is established.
					@Override
					public void onSubscribe(Subscription subscription) {

						// Store the subscription so that it can be accessed
						// from other methods of the Subscriber interface.
						this.subscription = subscription;

						log.info("--------ON SUBSCRIBE-------");
						log.info("Adding a subscriber and requesting first 2 items using thread: {}",
								Thread.currentThread().getName());

						// Tells the publisher that the subscriber is ready
						// to receive up to 2 items from the stream.
						//
						// The publisher cannot emit more items than the
						// outstanding demand requested by the subscriber.
						//
						// This is how a subscriber controls backpressure
						// using the Subscription object.
						subscription.request(2);
					}

					// Called every time the publisher emits an item.
					@Override
					public void onNext(String s) {

						// Irrespective of the number of items requested,
						// each invocation of onNext() receives only one item.
						//
						// Since the Flux is of type String, each emitted
						// item received here is a String.
						//
						// If the Flux was of type List<String>, each invocation
						// would receive one List<String> as an emitted item.
						System.out.println("Stream Emitted fruits: " + s);

						log.info("--------ON NEXT-------");
						log.info("Requesting 2 additional items from stream using thread: {}",
								Thread.currentThread().getName());

						// Request 2 additional items from the publisher.
						//
						// The newly requested demand is added to the existing
						// outstanding demand rather than replacing it.
						//
						// For example:
						// Initial demand                 = 2
						// After receiving Mango          = 1
						// After requesting 2 more items  = 3
						// After receiving Apple          = 2
						// After requesting 2 more items  = 4
						//
						// Since we are consuming 1 item and requesting 2
						// additional items every time, the outstanding
						// demand keeps increasing.
						//
						// Therefore, the current implementation does not
						// consume items in batches of 2.
						subscription.request(2);
					}

					// Called when the stream terminates due to an error.
					//
					// Once onError() is called, no further items will
					// be emitted as part of this subscription.
					@Override
					public void onError(Throwable throwable) {
						log.info("--------ON ERROR-------");
						log.error("Error caused: {}", throwable.getMessage());
					}

					// Called when the publisher successfully completes
					// emitting all the available items.
					//
					// Even if there is some outstanding demand, the publisher
					// can complete if there are no more items to emit.
					@Override
					public void onComplete() {
						log.info("--------ON COMPLETE-------");
						log.info("Stream completed");
					}
				}
		);

		/*
		 * UNDERSTANDING BACKPRESSURE:
		 *
		 * Backpressure is a mechanism in reactive programming that allows
		 * the subscriber to control how much data it receives from the
		 * publisher based on its processing capacity.
		 *
		 * WHY IS BACKPRESSURE REQUIRED?
		 *
		 * Consider a scenario where:
		 *
		 * - The publisher can produce 10,000 items per second.
		 * - The subscriber can consume only 100 items per second.
		 *
		 * If the publisher keeps producing and delivering items without
		 * considering the processing capacity of the subscriber, the
		 * unprocessed items may start accumulating in memory.
		 *
		 * This can lead to:
		 *
		 * - Excessive memory consumption.
		 * - Increased processing latency.
		 * - Potential OutOfMemoryError if buffering is unbounded.
		 *
		 * Backpressure helps prevent a fast publisher from overwhelming
		 * a slow subscriber by allowing the subscriber to communicate
		 * how many items it is ready to receive.
		 *
		 *
		 * HOW IS BACKPRESSURE CONTROLLED?
		 *
		 * The Subscriber uses the request() method of the Subscription
		 * interface to communicate its demand to the publisher.
		 *
		 * subscription.request(1):
		 * Allows the publisher to emit 1 additional item.
		 *
		 * subscription.request(2):
		 * Allows the publisher to emit 2 additional items.
		 *
		 * subscription.request(100):
		 * Allows the publisher to emit 100 additional items.
		 *
		 * subscription.request(Long.MAX_VALUE):
		 * Represents unbounded demand. The subscriber is effectively
		 * allowing the publisher to emit items without a demand limit.
		 *
		 * subscription.cancel():
		 * Cancels the subscription and requests the publisher to stop
		 * sending further items.
		 *
		 *
		 * WHAT HAPPENS WHEN THE OUTSTANDING DEMAND BECOMES ZERO?
		 *
		 * The publisher cannot emit any additional items to the subscriber
		 * until the subscriber requests more items.
		 *
		 * However, this does not mean that a thread has to remain blocked
		 * while waiting for additional demand.
		 *
		 * The publisher can simply stop delivering items and resume
		 * delivery when the subscriber requests additional items.
		 *
		 * Also, backpressure does not necessarily stop the underlying
		 * data source from producing data.
		 *
		 * Some data sources can control their production based on demand,
		 * whereas other data sources may continue producing data.
		 *
		 * Depending on the source and the configured backpressure strategy,
		 * Reactor may need to buffer, drop or signal an error for excess data.
		 *
		 *
		 * DEFAULT DEMAND WHEN USING A CONSUMER:
		 *
		 * Previously, we were subscribing to the publisher using:
		 *
		 * fruits.subscribe((fruit) -> {
		 *     System.out.println(fruit);
		 * });
		 *
		 * In this case, Reactor internally creates a subscriber and
		 * requests Long.MAX_VALUE on our behalf.
		 *
		 * Therefore, we are not manually controlling the demand.
		 *
		 * By providing our own implementation of the Subscriber interface,
		 * we can explicitly control when and how many additional items
		 * should be requested from the publisher.
		 *
		 *
		 * BACKPRESSURE VS ASYNCHRONOUS AND NON-BLOCKING EXECUTION:
		 *
		 * Backpressure controls the demand between a publisher and
		 * a subscriber.
		 *
		 * It does not directly control:
		 *
		 * - Which thread executes the reactive pipeline.
		 * - Whether the execution is synchronous or asynchronous.
		 * - Whether an operation is blocking or non-blocking.
		 * - How many items are emitted per second.
		 *
		 * In the current implementation, Flux.just() is a synchronous
		 * publisher and no asynchronous boundary has been introduced.
		 *
		 * Therefore, onSubscribe(), onNext() and onComplete() will all
		 * execute using the calling thread (main).
		 *
		 * Even though we have manually controlled demand using request(),
		 * the execution is still synchronous.
		 *
		 * If we introduce Thread.sleep() inside onNext(), the main thread
		 * will still remain blocked while processing each emitted item.
		 *
		 * Therefore, backpressure, asynchronous execution and non-blocking
		 * execution are separate concepts in reactive programming.
		 */
	}

	private void fluxLifecycleHooks() {

		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Assemble the reactive pipeline. The callbacks defined below
		// will not execute until we subscribe and receive the corresponding signals.
		fruits.map((fruit) -> {

					// map() accepts a Function that processes an emitted item
					// and returns a value downstream.
					// Simulate an error while processing Pineapple.
					if (fruit.equals("Pineapple"))
						throw new RuntimeException("I don't like Pineapple");

					return fruit;
				})

				// Accepts a Consumer<Subscription>.
				// Executes once when the subscription is established.
				.doOnSubscribe((subscription) -> {
					log.info("Subscribed to Stream");
				})

				// Accepts a Consumer<String>.
				// Executes for every item passing through this operator.
				// Pineapple will not reach here because map() throws an exception.
				.doOnNext((fruit) -> {
					log.info("----Do On Next----");
					System.out.println("Emitted Fruit:" + fruit);
				})

				// Accepts a Runnable.
				// Executes only when the stream completes successfully.
				.doOnComplete(() -> log.info("----Stream Completed----"))

				// Accepts a Consumer<Throwable>.
				// Observes the error and performs a side effect (logging).
				// It does not handle the error. The error signal is still
				// propagated downstream towards the subscriber.
				.doOnError((throwable -> log.error("Error occurred: {}", throwable.getMessage())))

				// Internally creates a subscriber and establishes a subscription.
				// Reactor calls subscription.request(Long.MAX_VALUE) by default,
				// representing unbounded demand.
				//
				// Therefore, we do not need to explicitly request each item.
				//
				// Since no error callback is provided to subscribe(),
				// Reactor reports ErrorCallbackNotImplemented.
				.subscribe();

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. LAZY EXECUTION:
		 *    Operators such as map() and doOn...() return a Flux,
		 *    allowing us to assemble the reactive pipeline.
		 *    Their callbacks execute only after subscription and
		 *    upon receiving the corresponding signals.
		 *
		 * 2. LIFECYCLE HOOKS:
		 *    Lifecycle hooks are used to observe signals and perform
		 *    side effects such as logging, debugging and monitoring.
		 *    They do not normally modify the signals.
		 *
		 * 3. DEFAULT DEMAND AND BACKPRESSURE:
		 *    When we call subscribe(), Reactor internally creates a
		 *    subscriber and calls subscription.request(Long.MAX_VALUE)
		 *    from its onSubscribe() callback.
		 *
		 *    This represents unbounded demand, meaning the subscriber
		 *    is ready to receive items without imposing a demand limit.
		 *
		 *    Unbounded demand does not mean that all items are emitted
		 *    simultaneously. Each item is still delivered through a
		 *    separate invocation of onNext().
		 *
		 *    If we want to manually control demand (backpressure),
		 *    we can provide our own implementation of Subscriber
		 *    and explicitly call subscription.request(n).
		 *
		 * 4. ERROR PROPAGATION:
		 *    doOnError() observes an error but does not handle it.
		 *    The error continues to propagate towards the subscriber.
		 *
		 *    To handle the terminal error at the subscriber, we can use:
		 *
		 *    .subscribe(
		 *        (fruit) -> {},
		 *        (throwable) -> log.error(throwable.getMessage())
		 *    );
		 *
		 * 5. TERMINAL SIGNALS:
		 *    onComplete() and onError() are terminal signals.
		 *    Since the current stream terminates due to an error,
		 *    doOnComplete() will not execute.
		 *
		 * 6. LAZY VS ASYNCHRONOUS EXECUTION:
		 *    Lazy execution does not imply asynchronous execution.
		 *    All callbacks in the current implementation execute
		 *    synchronously using the calling thread (main).
		 */
	}

	private void fluxOperators() {

		// range(start, count) creates a Flux of consecutive integers
		// starting from 1 and containing 10 elements.
		Flux<Integer> consecutiveNumberStream = Flux.range(1, 10);

		// Assembling the reactive pipeline.
		// Reactive streams are lazy in nature. Each operator returns a Flux,
		// allowing us to chain multiple operators together.
		// None of the callbacks below execute during pipeline assembly.
		consecutiveNumberStream = consecutiveNumberStream

				// map() accepts a Function and transforms each emitted item.
				// Here, we calculate the square of each number.
				.map(num -> num * num)

				// filter() accepts a Predicate that returns a boolean.
				// Only items satisfying the condition are passed downstream.
				.filter((square) -> square % 2 == 0)

				// doOnNext() accepts a Consumer and performs a side effect
				// without modifying the emitted item.
				.doOnNext(num -> log.info("Emitted Number From Stream: {}", num));

		// Triggers the execution of the assembled reactive pipeline.
		// Internally calls subscription.request(Long.MAX_VALUE),
		// representing unbounded demand.
		// Without subscribe(), none of the above callbacks will execute.
		consecutiveNumberStream.subscribe();

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. Pipeline assembly defines what operations should be performed.
		 *    Subscription triggers the execution of those operations.
		 *
		 * 2. Each item flows through the applicable operators in sequence.
		 *    The entire stream is not squared first and then filtered.
		 *
		 * 3. map() transforms items, filter() conditionally passes items
		 *    downstream, and doOnNext() performs side effects.
		 *
		 * 4. Lazy execution does not imply asynchronous execution.
		 *    The current pipeline executes synchronously on the main thread.
		 */
	}

	private void flatMapLearn() {

		// Outer Publisher: The original publisher that emits items
		// to the flatMap() operator.
		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash");

		// Assembling the reactive pipeline (lazy execution).
		//
		// flatMap() transforms each emitted item into a Publisher.
		// These newly created publishers are called Inner Publishers.
		//
		// flatMap() internally subscribes to the inner publishers
		// and merges their emissions into a single reactive stream.
		//
		// Explicitly specify Object as the generic type since the inner
		// Flux contains both String and Integer values.
		// Otherwise, Java infers a complex intersection type based on
		// the common interfaces implemented by both classes.
		names.flatMap(name -> Flux.<Object>just(name, name.length()))
				.doOnNext((item) -> log.info("Stream emitted item: {}", item.toString()))

				// Triggers pipeline execution with unbounded demand.
				.subscribe();

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. MAP VS FLATMAP:
		 *
		 *    map()     : Transforms each item into another item.
		 *    flatMap() : Transforms each item into a Publisher and
		 *                merges the emissions of the inner publishers.
		 *
		 *    flatMap() performs both mapping and flattening.
		 *    Therefore, a separate map() operation is not required.
		 *
		 *    The following approaches are equivalent in this example:
		 *
		 *    .map(name -> Flux.just(name, name.length()))
		 *    .flatMap(innerFlux -> innerFlux)
		 *
		 *    OR
		 *
		 *    .flatMap(name -> Flux.just(name, name.length()))
		 *
		 *
		 * 2. OUTER AND INNER PUBLISHERS:
		 *
		 *    Outer Publisher:
		 *    The original publisher that emits Alice, Bob, Charlie and Yash.
		 *
		 *    Inner Publishers:
		 *    The publishers returned by the flatMap() mapping function
		 *    for each item emitted by the outer publisher.
		 *
		 *    Alice   -> Flux.just("Alice", 5)
		 *    Bob     -> Flux.just("Bob", 3)
		 *    Charlie -> Flux.just("Charlie", 7)
		 *    Yash    -> Flux.just("Yash", 4)
		 *
		 *    flatMap() internally subscribes to these inner publishers
		 *    and merges their emissions into a single resulting Flux.
		 *
		 *    Final emissions: Alice, 5, Bob, 3, Charlie, 7, Yash, 4
		 *
		 *
		 * 3. ORDERING AND CONCURRENCY:
		 *
		 *    flatMap() does not guarantee ordering across inner publishers.
		 *    It can subscribe to another inner publisher without waiting
		 *    for the previous inner publisher to complete.
		 *
		 *    Restaurant Analogy:
		 *
		 *    Outer Publisher  : Customers placing orders.
		 *    Inner Publishers : Kitchens preparing individual orders.
		 *    flatMap()        : Waiter collecting and delivering prepared orders.
		 *
		 *    Assume the orders are being prepared concurrently:
		 *
		 *    Alice's order   -> Takes 3 seconds
		 *    Bob's order     -> Takes 1 second
		 *    Charlie's order -> Takes 2 seconds
		 *
		 *    Order placed    : Alice, Bob, Charlie
		 *    Order delivered : Bob, Charlie, Alice
		 *
		 *    The waiter does not need to wait for Alice's order before
		 *    delivering Bob's order.
		 *
		 *    Similarly, flatMap() merges emissions from inner publishers
		 *    as they become available.
		 *
		 *    In the current implementation, all inner publishers emit
		 *    immediately and synchronously, which is why we receive
		 *    results in the original order.
		 *
		 *    However, flatMap() does not automatically introduce
		 *    multithreading or asynchronous execution.
		 *
		 *    concatMap()         : Sequential inner subscriptions with ordering.
		 *    flatMapSequential() : Concurrent inner subscriptions with ordering.
		 *
		 *
		 * 4. WHAT IF AN INNER PUBLISHER EMITS NOTHING?
		 *
		 *    Reactive Streams do not allow null emissions.
		 *    Instead, we can return an empty publisher.
		 *
		 *    .flatMap(name -> {
		 *        if (name.equals("Bob"))
		 *            return Flux.empty();
		 *
		 *        return Flux.<Object>just(name, name.length());
		 *    })
		 *
		 *    Bob's inner publisher sends an onComplete() signal
		 *    without sending any onNext() signal.
		 *
		 *    Final emissions: Alice, 5, Charlie, 7, Yash, 4
		 *
		 *    Flux.empty() : Emits zero items.
		 *    Mono.empty() : Emits zero items.
		 *    Returning null from the mapper results in NullPointerException.
		 *
		 *    Therefore, Flux.flatMap() can produce zero, one or multiple
		 *    output items for each input item.
		 *
		 *
		 * 5. JAVA STREAMS VS REACTIVE STREAMS:
		 *
		 *    The fundamental concept of mapping and flattening is
		 *    the same in both Java Streams and Reactive Streams.
		 *
		 *    Java Streams:
		 *    .flatMap(name -> Stream.of(name, name.length()))
		 *
		 *    Reactive Streams:
		 *    .flatMap(name -> Flux.just(name, name.length()))
		 *
		 *    Java Stream's flatMap() consumes and flattens inner streams,
		 *    whereas Reactor's flatMap() subscribes to inner publishers
		 *    and merges their emissions.
		 *
		 *    Both support lazy execution.
		 *
		 *    Java Streams execute upon a terminal operation, whereas
		 *    reactive pipelines execute upon subscription and demand.
		 *
		 *    Java Streams are not Reactive Streams Publishers and
		 *    do not support Reactive Streams backpressure.
		 */
	}

	private void concatAndMerge() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh");
		Flux<String> movies = Flux.just("Interstellar", "Ramayana", "Avengers:Infinity War", "Thor: Love and Thunder");

		log.info("---------CONCAT---------------");

		// concat() combines multiple publishers sequentially into a single Flux.
		// It subscribes to the next publisher only after the previous one completes.
		// Publishers do not need to have an equal number of elements.
		Flux.concat(names, movies)
				.doOnNext((user_movies) -> {
					log.info("Concat Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("------------------------");

		// concatWith() works similarly to concat(), but appends the
		// emissions of the provided publisher after the calling publisher.
		movies.concatWith(names)
				.doOnNext((user_movies) -> {
					log.info("ConcatWith Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("---------MERGE---------------");

		// merge() combines emissions from multiple publishers into a single Flux.
		// Unlike concat(), it does not wait for one publisher to complete
		// before subscribing to another publisher.
		//
		// Since both publishers emit synchronously and immediately in this
		// example, the output appears ordered, similar to concat().
		Flux.merge(names, movies)
				.doOnNext((user_movies) -> {
					log.info("Merge Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("------------------------");

		// mergeWith() works similarly to merge(), but combines the
		// calling publisher with the provided publisher.
		movies.mergeWith(names)
				.doOnNext((user_movies) -> {
					log.info("MergeWith Stream emitted item: {}", user_movies);
				}).subscribe();


		/** Let's introduce some delay to observe the actual difference. */

		// delayElements() introduces a non-blocking delay before each emission.
		// It introduces an asynchronous boundary and uses Reactor's
		// parallel scheduler by default.
		names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh")
				.delayElements(Duration.ofMillis(300));

		movies = Flux.just("Interstellar", "Ramayana", "Avengers:Infinity War", "Thor: Love and Thunder")
				.delayElements(Duration.ofMillis(500));

		// Even though emissions are now asynchronous and may occur on
		// different threads, concatWith() still preserves publisher ordering.
		//
		// The second publisher (names) is subscribed to only after
		// the first publisher (movies) completes.
		//
		// Expected total execution time:
		// movies (4 * 500ms) + names (5 * 300ms) = 3500ms.

//    movies.concatWith(names)
//            .doOnNext((user_movies) -> {
//                log.info("ConcatWith(Delayed) Stream emitted item: {} using thread: {}",
//                        user_movies, Thread.currentThread().getName());
//            }).subscribe();


		// Both publishers can now emit concurrently.
		// mergeWith() combines their emissions as they become available.
		// Ordering across publishers is not guaranteed.
		//
		// Expected total execution time:
		// max(names (5 * 300ms), movies (4 * 500ms)) = 2000ms.
		//
		// Keep the above concatWith() block commented to observe
		// the output of mergeWith() independently.
		names.mergeWith(movies)
				.doOnNext((user_movies) -> log.info(
						"MergeWith(Delayed) Stream emitted item: {} using thread: {}",
						user_movies, Thread.currentThread().getName()))
				.subscribe();

		/*
		 * KEY LEARNINGS:
		 *
		 * 1. CONCAT VS MERGE:
		 *
		 *    concat() combines publishers sequentially.
		 *    It is similar to appending one list to another.
		 *
		 *    merge() combines emissions from publishers as they
		 *    become available, allowing emissions to interleave.
		 *
		 *    concat() guarantees ordering across publishers,
		 *    whereas merge() does not.
		 *
		 * 2. SYNCHRONOUS VS ASYNCHRONOUS EXECUTION:
		 *
		 *    Neither concat() nor merge() automatically introduces
		 *    asynchronous execution or multithreading.
		 *
		 *    Initially, both publishers emit synchronously using
		 *    the calling thread (main).
		 *
		 *    delayElements() introduces asynchronous execution
		 *    without blocking a thread for the duration of the delay.
		 *
		 *    Even with asynchronous publishers, concat() maintains
		 *    sequential subscriptions and publisher ordering.
		 *
		 * 3. REUSABILITY OF REACTIVE PUBLISHERS:
		 *
		 *    Unlike Java Streams, publishers created using Flux.just()
		 *    can be subscribed to multiple times.
		 *
		 *    For example:
		 *
		 *    movies.concatWith(movies).subscribe();
		 *
		 *    concatWith() internally subscribes to the same publisher
		 *    twice, resulting in each movie being emitted twice.
		 *
		 *    Each subscription maintains its own state and demand.
		 *
		 * 4. LAZY EXECUTION:
		 *
		 *    concat(), concatWith(), merge() and mergeWith()
		 *    return a Flux representing the assembled pipeline.
		 *
		 *    No items are emitted during pipeline assembly.
		 *    Execution begins upon subscription and demand.
		 *
		 * 5. ASYNCHRONOUS SUBSCRIPTIONS:
		 *
		 *    After introducing delayElements(), subscribe() can return
		 *    before the reactive pipeline completes.
		 *
		 *    Therefore, if both delayed examples are uncommented,
		 *    their executions may overlap and their logs may interleave,
		 *    making it difficult to observe them independently.
		 */
	}

	private void errorHandling() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh");

		log.info("-------- On Error Return --------");

		// onErrorReturn() intercepts the upstream onError() signal
		// and emits a static fallback value.
		//
		// The original upstream sequence terminates upon error.
		// The downstream sequence emits the fallback value and completes.
		names.map((name) -> {
					if (name.equals("Bob"))
						throw new RuntimeException("Bob throws error");
					return name;
				})
				.onErrorReturn("Default Value")
				.subscribe(
						name -> log.info("Name is: {}", name)
				);


		log.info("-------- On Error Resume --------");

		// onErrorResume() accepts a Function that receives a Throwable
		// and returns a fallback Publisher.
		//
		// The original upstream sequence terminates upon error,
		// and Reactor internally subscribes to the fallback publisher.
		//
		// If the fallback publisher also encounters an error,
		// that error is propagated downstream.
		names.map((name) -> {
					if (name.equals("Bob"))
						throw new RuntimeException("Bob throws error");
					return name;
				})
				.onErrorResume((throwable) -> {
							log.error("Error: {}", throwable.getMessage());
							return Flux.just("Cuty", "Krishna", "Sagar");
						}
				)
				.subscribe(
						name -> log.info("Name is: {}", name)

//                  Error consumer to handle any unrecovered error.
//                  , throwable -> log.error("Error: {}", throwable.getMessage())
				);


		log.info("-------- On Error Map --------");

		// onErrorMap() transforms an existing exception into another exception.
		// It accepts a Function that receives and returns a Throwable.
		//
		// Internally, onErrorMap() uses onErrorResume() with Mono.error()
		// as the fallback publisher.
		//
		// Instead of recovering from the error, the fallback publisher
		// propagates the transformed exception through an onError() signal.
		names.map((name) -> {
					if (name.equals("Bob"))
						throw new RuntimeException("Bob throws error");
					return name;
				})
				.onErrorMap((throwable) -> {

					// Returning an exception object, not throwing it.
					// Returning a checked exception does not require
					// a try-catch block or a throws declaration.
					return new NameException("Name:" + throwable.getMessage());
				})
				.subscribe(
						name -> log.info("Name is: {}", name),

						// Handles the transformed exception received
						// through the terminal onError() signal.
						throwable -> log.error("Error: {}", throwable.getMessage())
				);


		/*
		 * KEY LEARNINGS:
		 *
		 * 1. ERROR SIGNAL IN REACTIVE STREAMS:
		 *
		 *    Both onError() and onComplete() are terminal signals.
		 *
		 *    Once an upstream sequence encounters a terminal error,
		 *    it cannot continue emitting the remaining items within
		 *    that subscription.
		 *
		 *    Error recovery operators replace the failed upstream
		 *    sequence rather than resume it from the point of failure.
		 *
		 *
		 * 2. onErrorReturn():
		 *
		 *    Provides a static fallback value upon encountering an error.
		 *
		 *    It does not replace only the failed item and continue
		 *    processing the remaining items.
		 *
		 *    Upstream termination   : onError()
		 *    Downstream termination : onComplete()
		 *
		 *    Original sequence : Alice, Bob, Charlie, Yash, Shubh
		 *    Final emissions   : Alice, Default Value
		 *
		 *
		 * 3. onErrorResume():
		 *
		 *    Switches to a fallback publisher upon encountering an error.
		 *
		 *    The fallback publisher can emit zero, one or multiple items.
		 *    It can be a Mono or a Flux.
		 *
		 *    Original sequence : Alice, Bob, Charlie, Yash, Shubh
		 *    Final emissions   : Alice, Cuty, Krishna, Sagar
		 *
		 *    If the fallback publisher completes successfully,
		 *    an onComplete() signal is propagated downstream.
		 *
		 *    If the fallback publisher encounters an error,
		 *    an onError() signal is propagated downstream.
		 *
		 *    The same onErrorResume() operator does not recursively
		 *    handle errors occurring within its own fallback publisher.
		 *
		 *    Additional downstream error-handling operators can
		 *    be used to recover from fallback failures.
		 *
		 *    Example:
		 *
		 *    .onErrorResume(throwable -> fallbackPublisher)
		 *    .onErrorReturn("Default Value")
		 *
		 *
		 * 4. UNDERSTANDING THE FUNCTION INTERFACE:
		 *
		 *    Java's Function interface is defined as:
		 *
		 *    public interface Function<T, R> {
		 *        R apply(T t);
		 *    }
		 *
		 *    T : Input type.
		 *    R : Return type.
		 *
		 *    It accepts an input of type T and returns an output of type R.
		 *
		 *
		 * 5. INTERNAL IMPLEMENTATION OF onErrorResume():
		 *
		 *    public final Flux<T> onErrorResume(
		 *        Function<? super Throwable,
		 *                 ? extends Publisher<? extends T>> fallback) {
		 *
		 *        return onAssembly(new FluxOnErrorResume(this, fallback));
		 *    }
		 *
		 *    ? super Throwable:
		 *    The function must be capable of accepting a Throwable.
		 *    Its input type can be Throwable or a parent type like Object.
		 *
		 *    ? extends Publisher<? extends T>:
		 *    The function must return a Publisher whose emitted items
		 *    are of type T or a subtype of T.
		 *
		 *    Simplified representation:
		 *
		 *    Function<Throwable, Publisher<T>>
		 *
		 *    this:
		 *    Refers to the upstream publisher on which the operator is called.
		 *
		 *    FluxOnErrorResume:
		 *    An operator-specific publisher containing the upstream
		 *    publisher and the fallback function.
		 *
		 *    onAssembly():
		 *    An internal Reactor method supporting assembly-time hooks,
		 *    instrumentation and debugging.
		 *
		 *    It does not trigger subscription or execute the fallback.
		 *
		 *    Upon receiving an error signal, Reactor internally performs
		 *    the equivalent of:
		 *
		 *    Publisher<? extends T> fallbackPublisher =
		 *            fallback.apply(throwable);
		 *
		 *    Reactor then subscribes to the fallback publisher.
		 *
		 *
		 * 6. INTERNAL IMPLEMENTATION OF onErrorMap():
		 *
		 *    public final Flux<T> onErrorMap(
		 *        Function<? super Throwable,
		 *                 ? extends Throwable> mapper) {
		 *
		 *        return onErrorResume(e -> Mono.error(mapper.apply(e)));
		 *    }
		 *
		 *    Interestingly, onErrorMap() internally uses onErrorResume().
		 *
		 *    However, instead of returning a fallback publisher that
		 *    emits data, it returns a publisher that signals an error.
		 *
		 *    Execution flow:
		 *
		 *    a. Bob causes a RuntimeException inside map().
		 *
		 *    b. The original upstream sequence terminates with onError().
		 *
		 *    c. mapper.apply(e) transforms the original RuntimeException
		 *       into a NameException object.
		 *
		 *    d. Mono.error() creates an error-producing fallback publisher.
		 *
		 *    e. onErrorResume() internally subscribes to that publisher.
		 *
		 *    f. The fallback publisher signals onError(NameException)
		 *       downstream.
		 *
		 *    Therefore, onErrorMap() transforms an exception but
		 *    does not recover from it.
		 *
		 *    Comparison of fallback publishers:
		 *
		 *    Flux.just(...) : onNext() signal(s), followed by onComplete().
		 *    Mono.empty()   : onComplete() without any onNext() signal.
		 *    Mono.error()   : onError() without any onNext() signal.
		 *
		 *    The transformed exception can still be recovered from
		 *    using another downstream error-handling operator.
		 *
		 *    Example:
		 *
		 *    .onErrorMap(e -> new NameException(e.getMessage()))
		 *    .onErrorReturn("Default Value")
		 *
		 *
		 * 7. RETURNING VS THROWING AN EXCEPTION:
		 *
		 *    return new NameException("Error");
		 *
		 *    Creates and returns an exception object.
		 *
		 *    throw new NameException("Error");
		 *
		 *    Throws an exception onto the current execution stack.
		 *
		 *    NameException extends Exception and is a checked exception.
		 *
		 *    Function.apply() does not declare throws Exception.
		 *    Therefore, throwing a checked exception directly inside
		 *    the Function would result in a compilation error.
		 *
		 *    However, returning a checked exception object is valid
		 *    and does not require try-catch or a throws declaration.
		 *
		 *    Java captures the stack trace when an exception object
		 *    is constructed by default.
		 *
		 *    This is why the stack trace points to the following line,
		 *    even though the exception is returned rather than thrown:
		 *
		 *    return new NameException("Name:" + throwable.getMessage());
		 *
		 *
		 * 8. DEFAULT ERROR HANDLING AND onErrorDropped:
		 *
		 *    If the transformed exception reaches the final subscriber
		 *    and no error consumer has been provided, Reactor reports:
		 *
		 *    Operator called default onErrorDropped
		 *
		 *    reactor.core.Exceptions$ErrorCallbackNotImplemented
		 *
		 *    ErrorCallbackNotImplemented wraps the exception received
		 *    by a subscriber without an implemented error consumer.
		 *
		 *    To handle this terminal error, provide an error consumer:
		 *
		 *    .subscribe(
		 *        name -> log.info("Name is: {}", name),
		 *        throwable -> log.error("Error: {}", throwable.getMessage())
		 *    );
		 *
		 *    Providing an error consumer handles the terminal error,
		 *    but does not recover or restart the terminated sequence.
		 *
		 *
		 * 9. WHY TRADITIONAL TRY-CATCH IS NOT SUFFICIENT:
		 *
		 *    Traditional exception handling is stack-based.
		 *    Reactive exception handling is signal-based.
		 *
		 *    Reactive pipelines are lazy in nature.
		 *    During pipeline assembly, callbacks inside operators
		 *    such as map() are not executed.
		 *
		 *    Therefore, wrapping pipeline assembly inside a try-catch
		 *    block cannot catch errors occurring during later execution.
		 *
		 *    Even if subscribe() is placed inside the try-catch block,
		 *    Reactor generally converts exceptions thrown by operators
		 *    into onError() signals instead of throwing them back
		 *    to the calling method.
		 *
		 *    Furthermore, asynchronous operations may execute on a
		 *    different thread after the calling method has returned.
		 *
		 *    A traditional try-catch block cannot catch exceptions
		 *    occurring on another thread's execution stack.
		 *
		 *    However, try-catch is still useful for imperative operations
		 *    inside operator callbacks or exceptions thrown directly
		 *    during pipeline assembly.
		 *
		 *
		 * 10. ERROR OBSERVATION VS TRANSFORMATION VS RECOVERY:
		 *
		 *    doOnError()       : Observes an error without recovering.
		 *
		 *    onErrorReturn()   : Recovers using a static fallback value.
		 *
		 *    onErrorResume()   : Recovers using a fallback publisher,
		 *                        provided that publisher succeeds.
		 *
		 *    onErrorMap()      : Transforms an exception into another.
		 *
		 *    onErrorComplete() : Replaces onError() with onComplete().
		 *
		 *    Error Consumer    : Handles the terminal error received
		 *                        by the final subscriber.
		 *
		 *
		 * 11. LAZY EXECUTION AND OPERATOR PLACEMENT:
		 *
		 *    Error-handling operators return a new Flux during assembly.
		 *
		 *    Their fallback and exception transformation functions
		 *    execute only when an upstream error signal is received.
		 *
		 *    Error-handling operators handle errors propagated from
		 *    upstream operators, not downstream operators.
		 *
		 *    Neither error handling nor recovery automatically
		 *    introduces asynchronous execution or multithreading.
		 *
		 *
		 * 12. REUSABILITY OF THE ORIGINAL PUBLISHER:
		 *
		 *    Although an individual subscription terminates upon error,
		 *    the original Flux.just() publisher remains reusable.
		 *
		 *    Each subscription maintains its own state and demand.
		 *    Therefore, all three examples independently start from Alice.
		 */
	}

	class NameException extends Exception{
		NameException(String message){
			super(message);
		}
	}

}