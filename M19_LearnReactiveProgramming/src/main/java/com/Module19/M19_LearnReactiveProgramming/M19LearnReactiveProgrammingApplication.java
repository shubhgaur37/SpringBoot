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
//     fluxMonoIntro();
//     fluxFullSubscribe();
//     fluxLifecycleHooks();

		/** Operators : Uncomment to run */
//     fluxOperators();
//     flatMapLearn();
//     concatAndMerge();
//     zipDemoCombinedOutput();
//     errorHandling();
		reactiveNumberProcessor();
	}

	private void reactiveNumberProcessor() {

		Mono<List<Integer>> collectNumbersPipeline = Flux.range(1, 20)

				// Retain even numbers.
				.filter(num -> num % 2 == 0)

				// Multiply each number by 10.
				.map(num -> num * 10)

				// Overlap independent non-blocking delays; delayElement() supplies the async boundary.
				// flatMap() merges emissions without guaranteeing source order.
				.flatMap(num -> Mono.just(num).delayElement(Duration.ofMillis(500)))

				// Skip the first two merged emissions, not necessarily 20 and 40.
				.skip(2)

				// Observe subscription.
				.doOnSubscribe((subscription) -> {
					log.info("Subscribed to Number Stream");
				})

				// Observe each number remaining after skip().
				.doOnNext((num) -> {
					log.info("----Do On Next----");
					System.out.println("Emitted Number:" + num);
				})

				// Observe successful upstream completion before collection.
				.doOnComplete(() -> log.info("----Stream Completed----"))

				// Log upstream errors without recovering.
				.doOnError((throwable -> log.error("Error occurred: {}", throwable.getMessage())))

				// Collect emissions on successful completion: Flux<Integer> -> Mono<List<Integer>>.
				.collectList()

				// Recover with a whole fallback List after collection; discard partial results.
				.onErrorReturn(List.of(999));

		// Subscribe and print the resulting list.
		collectNumbersPipeline.subscribe(
				collectedNumbers -> log.info("Final List: {}", collectedNumbers)
		);
	}

	private void zipDemoCombinedOutput() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie");
		Flux<Integer> scores = Flux.just(85, 92, 78, 53);

		// Pair items by position; stop when no more pairs can be formed.
		names.zipWith(scores)

				// Transform each Tuple2 into a formatted String.
				.map((combined_items_tuple) -> combined_items_tuple.getT1()
						+ " scored " + combined_items_tuple.getT2())

				// Subscribe with unbounded demand.
				.subscribe((item) -> System.out.println(item));
	}

	private void fluxMonoIntro() {

		// Mono emits at most one item; just() captures an existing value.
		Mono<String> favouriteFruit = Mono.just("MuskMelon");

		log.info("Subscribing Mono using Thread: {}", Thread.currentThread().getName());

		// Synchronous source: the consumer executes on the subscribing thread.
		favouriteFruit.subscribe((fruit) -> {
			log.info("Mono Subscribe called using Thread:{}", Thread.currentThread().getName());
			System.out.println("Favourite Fruit: " + fruit + " called using Thread: " + Thread.currentThread().getName());
		});

		log.info("Subscribing Flux using Thread: {}", Thread.currentThread().getName());

		// Flux can emit zero to many items.
		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Measure the time spent in this synchronous subscription.
		long start = System.currentTimeMillis();

		fruits
				// Observe the subscription once.
				.doOnSubscribe((subscription) -> {
					log.info("Flux Subscribe called using Thread: {}",
							Thread.currentThread().getName());
				})

				// Consumer runs for every emitted item.
				.subscribe((fruit) -> {
					try {
						// Simulate blocking work; the executing thread cannot do other work while sleeping.
						Thread.sleep(1000);
					} catch (InterruptedException e) {
						throw new RuntimeException(e);
					}

					System.out.println("Fruit: " + fruit +
							" called using Thread: " + Thread.currentThread().getName());
				});

		// The synchronous subscription returns after all five fruits are processed.
		log.info("Total Time Taken: {} ms", System.currentTimeMillis() - start);
	}

	private void fluxFullSubscribe() {

		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Use a custom Subscriber to control demand explicitly.
		fruits.subscribe(
				new Subscriber<>() {

					// Retain the subscription for requests and cancellation.
					private Subscription subscription;

					@Override
					// Establish the subscription and request the initial two items.
					public void onSubscribe(Subscription subscription) {

						this.subscription = subscription;

						log.info("--------ON SUBSCRIBE-------");
						log.info("Adding a subscriber and requesting first 2 items using thread: {}",
								Thread.currentThread().getName());

						// Request up to two initial items.
						subscription.request(2);
					}

					@Override
					// Each onNext receives one item, regardless of requested demand.
					public void onNext(String s) {

						System.out.println("Stream Emitted fruits: " + s);

						log.info("--------ON NEXT-------");
						log.info("Requesting 2 additional items from stream using thread: {}",
								Thread.currentThread().getName());

						// Add two more credits after consuming one item; demand grows.
						subscription.request(2);
					}

					@Override
					// Terminal failure: no more emissions in this subscription.
					public void onError(Throwable throwable) {
						log.info("--------ON ERROR-------");
						log.error("Error caused: {}", throwable.getMessage());
					}

					@Override
					// Successful completion does not require demand to reach zero.
					public void onComplete() {
						log.info("--------ON COMPLETE-------");
						log.info("Stream completed");
					}
				}
		);
	}

	private void fluxLifecycleHooks() {

		Flux<String> fruits = Flux.just("Mango", "Apple", "Banana", "Kiwi", "Pineapple");

		// Simulate an upstream failure while processing Pineapple.
		fruits.map((fruit) -> {

					if (fruit.equals("Pineapple"))
						throw new RuntimeException("I don't like Pineapple");

					return fruit;
				})

				// Observe subscription.
				.doOnSubscribe((subscription) -> {
					log.info("Subscribed to Stream");
				})

				// Observe successful emissions before the error.
				.doOnNext((fruit) -> {
					log.info("----Do On Next----");
					System.out.println("Emitted Fruit:" + fruit);
				})

				// Runs only on successful completion.
				.doOnComplete(() -> log.info("----Stream Completed----"))

				// Observe the error; it still propagates to the subscriber.
				.doOnError((throwable -> log.error("Error occurred: {}", throwable.getMessage())))

				// No error consumer is supplied: this deliberately demonstrates default error reporting.
				.subscribe();
	}

	private void fluxOperators() {

		// range(start, count) creates consecutive integers.
		Flux<Integer> consecutiveNumberStream = Flux.range(1, 10);

		// Assemble the lazy pipeline.
		consecutiveNumberStream = consecutiveNumberStream

				// Square each emitted number.
				.map(num -> num * num)

				// Pass only even squares downstream.
				.filter((square) -> square % 2 == 0)

				// Observe emissions without transforming them.
				.doOnNext(num -> log.info("Emitted Number From Stream: {}", num));

		// Trigger execution with unbounded demand.
		consecutiveNumberStream.subscribe();
	}

	private void flatMapLearn() {

		// Outer publisher emits names.
		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash");

		// Map each name to an inner publisher and merge its emissions.
		// Object explicitly accommodates both String and Integer.
		names.flatMap(name -> Flux.<Object>just(name, name.length()))
				.doOnNext((item) -> log.info("Stream emitted item: {}", item.toString()))

				// Trigger execution; these inner publishers are synchronous.
				.subscribe();
	}

	private void concatAndMerge() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh");
		Flux<String> movies = Flux.just("Interstellar", "Ramayana", "Avengers:Infinity War", "Thor: Love and Thunder");

		log.info("---------CONCAT---------------");

		// Subscribe sequentially, preserving publisher order.
		Flux.concat(names, movies)
				.doOnNext((user_movies) -> {
					log.info("Concat Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("------------------------");

		// Append names after movies completes.
		movies.concatWith(names)
				.doOnNext((user_movies) -> {
					log.info("ConcatWith Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("---------MERGE---------------");

		// Merge without waiting for previous completion; immediate sources may appear ordered.
		Flux.merge(names, movies)
				.doOnNext((user_movies) -> {
					log.info("Merge Stream emitted item: {}", user_movies);
				}).subscribe();

		log.info("------------------------");

		// Merge both sources into one Flux.
		movies.mergeWith(names)
				.doOnNext((user_movies) -> {
					log.info("MergeWith Stream emitted item: {}", user_movies);
				}).subscribe();

		/** Let's introduce some delay to observe the actual difference. */

		// Introduce sequential non-blocking delays per source.
		names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh")
				.delayElements(Duration.ofMillis(300));

		movies = Flux.just("Interstellar", "Ramayana", "Avengers:Infinity War", "Thor: Love and Thunder")
				.delayElements(Duration.ofMillis(500));

//    movies.concatWith(names)
//            .doOnNext((user_movies) -> {
//                log.info("ConcatWith(Delayed) Stream emitted item: {} using thread: {}",
//                        user_movies, Thread.currentThread().getName());
//            }).subscribe();

		// Merge delayed sources concurrently; expected duration is about 2000ms.
		names.mergeWith(movies)
				.doOnNext((user_movies) -> log.info(
						"MergeWith(Delayed) Stream emitted item: {} using thread: {}",
						user_movies, Thread.currentThread().getName()))
				.subscribe();
	}

	private void errorHandling() {

		Flux<String> names = Flux.just("Alice", "Bob", "Charlie", "Yash", "Shubh");

		// Recover with one static fallback; the original sequence terminates.
		log.info("-------- On Error Return --------");

		names.map((name) -> {
					if (name.equals("Bob"))
						throw new RuntimeException("Bob throws error");
					return name;
				})
				.onErrorReturn("Default Value")
				.subscribe(
						name -> log.info("Name is: {}", name)
				);

		// Switch to a fallback publisher; a fallback error can propagate downstream.
		log.info("-------- On Error Resume --------");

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

		// Transform the exception without recovering from it.
		log.info("-------- On Error Map --------");

		names.map((name) -> {
					if (name.equals("Bob"))
						throw new RuntimeException("Bob throws error");
					return name;
				})
				// Internally uses onErrorResume(e -> Mono.error(mapper.apply(e))).
				.onErrorMap((throwable) -> {

					// Return an exception object rather than throwing a checked exception.
					return new NameException("Name:" + throwable.getMessage());
				})
				.subscribe(
						name -> log.info("Name is: {}", name),

						// Handle the terminal error at the subscriber.
						throwable -> log.error("Error: {}", throwable.getMessage())
				);
	}

	class NameException extends Exception{
		NameException(String message){
			super(message);
		}
	}

}
