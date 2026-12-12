package com.ProjectReactorDemo.M20_Bookstore.service;

import com.ProjectReactorDemo.M20_Bookstore.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_Bookstore.error.ApiError;
import com.ProjectReactorDemo.M20_Bookstore.error.ResourceNotFoundException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.concurrent.TimeoutException;

@Service
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@RequiredArgsConstructor
@Slf4j
public class AuthorService {

    WebClient authorWebClient;

    /*
     * ==========================================================
     * KEY LEARNINGS: TIMEOUT, RETRY AND ERROR PROPAGATION
     * ==========================================================
     *
     * 1. timeout():
     *
     *    Specifies how long a publisher can take to emit
     *    its result before propagating a TimeoutException.
     *
     *    The upstream subscription is cancelled when the
     *    timeout occurs.
     *
     *
     * 2. retry() VS retryWhen():
     *
     *    retry(2):
     *        Retries all errors up to 2 times.
     *
     *    retryWhen():
     *        Allows us to configure:
     *
     *        - Maximum retry attempts.
     *        - Exception filtering.
     *        - Retry delays.
     *        - Exponential backoff.
     *        - Retry logging.
     *        - Retry exhaustion behaviour.
     *
     *
     * 3. RETRY MECHANISM:
     *
     *    Retrying a reactive operation means resubscribing
     *    to the upstream publisher.
     *
     *    In the case of WebClient, this causes another HTTP
     *    request to be executed.
     *
     *    A terminated publisher does not continue executing
     *    from the point where the failure occurred.
     *
     *    Instead, the upstream operation is subscribed to again.
     *
     *
     * 4. NUMBER OF ATTEMPTS:
     *
     *    Retry.backoff(2, Duration.ofMillis(300))
     *
     *    Maximum retries = 2.
     *    Initial attempt = 1.
     *
     *    Therefore, maximum total attempts = 3.
     *
     *
     * 5. EXPONENTIAL BACKOFF:
     *
     *    Exponential backoff increases the delay between
     *    successive retry attempts.
     *
     *    With an initial backoff of 300ms and no jitter:
     *
     *        Retry 1 -> 300ms
     *        Retry 2 -> 600ms
     *        Retry 3 -> 1200ms
     *
     *    This avoids repeatedly overwhelming a service
     *    that may already be experiencing failures.
     *
     *    The waiting duration is non-blocking.
     *
     *
     * 6. JITTER:
     *
     *    Jitter introduces randomness into retry delays.
     *
     *    This prevents multiple clients from retrying
     *    simultaneously and overwhelming the remote server.
     *
     *    Retry.backoff() uses a default jitter factor of 0.5.
     *
     *    .jitter(0) disables this random variation.
     *
     *
     * 7. SELECTIVE RETRY:
     *
     *    .filter(ex -> ex instanceof TimeoutException)
     *
     *    The filter is a Predicate<Throwable>.
     *
     *    If the predicate returns true, the exception
     *    is eligible for retry.
     *
     *    If the predicate returns false, the original
     *    exception propagates downstream immediately.
     *
     *    Not every failure should be retried.
     *
     *    For example, retrying an invalid request that
     *    produces HTTP 400 is generally unnecessary.
     *
     *
     * 8. doBeforeRetry():
     *
     *    Accepts a Consumer<Retry.RetrySignal>.
     *
     *    Used to perform side effects such as logging
     *    before the retry trigger.
     *
     *    It does not recover from or transform the exception.
     *
     *
     * 9. onRetryExhaustedThrow():
     *
     *    Allows us to customize the exception propagated
     *    when all permitted retries have been exhausted.
     *
     *    Accepts a BiFunction containing:
     *
     *        RetryBackoffSpec -> Retry configuration.
     *        RetrySignal      -> Current retry information.
     *        Throwable        -> Exception to propagate.
     *
     *    signal.failure() retrieves the last failure.
     *
     *    Preserving it as the cause helps retain the
     *    original stack trace and debugging information.
     *
     *
     * 10. OPERATOR ORDERING:
     *
     *     Reactive error-handling operators only observe
     *     errors propagated by their upstream publishers.
     *
     *     Consider:
     *
     *         .timeout(...)
     *         .retryWhen(...)
     *         .onErrorMap(...)
     *
     *     retryWhen() receives the original TimeoutException.
     *
     *     It does not receive the RuntimeException created
     *     by the downstream onErrorMap().
     *
     *     Therefore, retry filtering must use the exception
     *     type that exists at that point in the pipeline.
     *
     *
     * 11. TIMEOUT PLACEMENT:
     *
     *     timeout() before retryWhen():
     *
     *         Applies a separate timeout to each attempt.
     *
     *     timeout() after retryWhen():
     *
     *         Applies a timeout to the overall retry pipeline,
     *         including the original request and retry delays.
     *
     *
     * 12. RETRY AND ERROR LOGGING:
     *
     *     doOnError() before retryWhen():
     *
     *         Observes every failed attempt.
     *
     *     doBeforeRetry():
     *
     *         Observes failures that actually trigger retries.
     *
     *     doOnError() after retryWhen():
     *
     *         Observes the final propagated error.
     *
     *
     * 13. onErrorMap():
     *
     *     Transforms one exception into another exception.
     *
     *     It does not recover the reactive pipeline.
     *
     *     If onRetryExhaustedThrow() already constructs the
     *     required exception, an additional onErrorMap()
     *     may not be necessary.
     *
     *
     * 14. RETRY AND IDEMPOTENCY:
     *
     *     Retrying a POST request can be dangerous because
     *     the previous request may have succeeded on the
     *     server even though the client experienced a timeout.
     *
     *     Cancelling the client subscription does not
     *     guarantee cancellation of remote database operations.
     *
     *     Our createAuthor() implementation follows
     *     find-or-create semantics, reducing the risk
     *     of duplicate author creation during retries.
     *
     *     However, concurrent find-or-create requests may
     *     still encounter unique constraint violations.
     *
     * ==========================================================
     */
    public Mono<AuthorDTO> createAuthor(AuthorDTO authorDTO) {

        return authorWebClient
                .post()
                .uri("")
                .bodyValue(authorDTO)
                .retrieve()
                .bodyToMono(AuthorDTO.class)

                // Allows a maximum of 2 seconds for the upstream
                // Mono to emit its result.
                //
                // If the result is not received within this duration,
                // Reactor cancels the upstream subscription and
                // propagates a TimeoutException as an onError signal.
                //
                // Since timeout() is placed before retryWhen(),
                // each retry attempt gets its own 2-second timeout.
                .timeout(Duration.ofSeconds(2))

                // retryWhen() resubscribes to the upstream publisher
                // when an eligible error occurs.
                //
                // This means the HTTP request is executed again.
                //
                // Retry.backoff(2, Duration.ofMillis(300)):
                //
                // 2   -> Maximum number of retries.
                // 300 -> Minimum backoff duration in milliseconds.
                //
                // Total attempts:
                // 1 original request + 2 retries = 3 requests.
                //
                // Unlike retry(2), retryWhen() allows us to configure
                // retry conditions, delays and exhaustion behaviour.
                .retryWhen(Retry.backoff(2, Duration.ofMillis(300))

                        // Retries only when the propagated exception
                        // is a TimeoutException.
                        //
                        // Other exceptions, such as HTTP 400 or 500,
                        // will immediately propagate downstream.
                        //
                        // The filter receives the original exception
                        // because onErrorMap() is placed after retryWhen().
                        .filter(ex -> ex instanceof TimeoutException)

                        // Performs a side effect before the retry trigger.
                        //
                        // RetrySignal contains information about the
                        // failure and the number of retries performed.
                        //
                        // totalRetries() is zero-based, so adding 1
                        // gives the current retry attempt number.
                        .doBeforeRetry(signal ->
                                log.info("Retry attempt {} for Author: {}",
                                        signal.totalRetries() + 1,
                                        authorDTO))

                        // Invoked when all permitted retries have
                        // been exhausted.
                        //
                        // By default, Reactor propagates a retry
                        // exhaustion exception.
                        //
                        // This function allows us to specify our own
                        // exception instead.
                        //
                        // signal.failure() retrieves the last exception,
                        // which we preserve as the underlying cause.
                        .onRetryExhaustedThrow((spec, signal) ->
                                new RuntimeException(
                                        "Author Service Down after max retries of 2",
                                        signal.failure())))

                // Logs HTTP response-related errors.
                //
                // This executes only when the propagated exception
                // is a WebClientResponseException or its subclass.
                //
                // Since it is placed after retryWhen(), it receives
                // only the final propagated failure, not every
                // intermediate retry failure.
                //
                // doOnError() performs a side effect without
                // modifying or recovering from the exception.
                .doOnError(WebClientResponseException.class, error -> {

                    // Extracts the HTTP status returned by AuthorService.
                    System.out.println(error.getStatusCode());

                    // Extracts the actual error response body
                    // returned by AuthorService.
                    System.out.println(error.getResponseBodyAsString());
                });

        /*
         * ==========================================================
         * KEY LEARNINGS: REACTIVE ERROR HANDLER CHAINING
         * ==========================================================
         *
         * 1. Reactive operators are chained in a sequential manner.
         *
         *    Values, completion signals and error signals propagate
         *    downstream through the reactive pipeline.
         *
         * 2. Error-handling operators only observe errors propagated
         *    by their upstream publishers.
         *
         *    They cannot intercept errors generated by downstream
         *    operators.
         *
         * 3. Unlike traditional try-catch blocks, reactive error
         *    handling is not necessarily limited to the first
         *    matching error handler.
         *
         * 4. doOnError() observes an error without consuming it.
         *
         *    The same exception continues downstream, allowing
         *    subsequent error handlers to execute.
         *
         * 5. onErrorMap() transforms an exception into another
         *    exception without recovering from the failure.
         *
         *    Subsequent error handlers receive the transformed
         *    exception and may also execute if their conditions match.
         *
         * 6. onErrorResume() switches to an alternative publisher.
         *
         *    If the fallback completes successfully, the original
         *    error no longer propagates downstream.
         *
         *    If the fallback itself fails, subsequent error handlers
         *    can intercept the new error.
         *
         * 7. Normal value-processing operators such as map() and
         *    flatMap() are skipped while an error is propagating.
         *
         *    Error-handling operators can still execute.
         *
         * 8. Operator ordering determines which exception each
         *    error-handling operator receives.
         *
         * 9. Multiple error handlers can execute for a single
         *    original failure if the error continues downstream.
         *
         *    Successful recovery, rather than simply matching
         *    an exception, stops the original error propagation.
         *
         * ==========================================================
         */
    }

    public Mono<Void> linkBookToAuthor(Long authorId, Long bookId) {

        return authorWebClient
                .post()
                .uri("/{authorId}/books/{bookId}", authorId, bookId)
                .retrieve()

                // Handles all HTTP 4xx responses from AuthorService.
                .onStatus(HttpStatusCode::is4xxClientError, response -> {

                    // If the referenced author does not exist,
                    // propagate a ResourceNotFoundException.
                    if (response.statusCode().value() == 404)
                        return Mono.just(new ResourceNotFoundException(
                                "Author", authorId.toString()));

                    // For all other HTTP 4xx responses, deserialize
                    // the remote error response into ApiError.
                    return response.bodyToMono(ApiError.class)

                            // Converts the remote error message into
                            // an IllegalArgumentException.
                            .map(apiError -> new IllegalArgumentException(
                                    apiError.message()))

                            // Provides a fallback exception if the
                            // response body is empty.
                            .switchIfEmpty(Mono.fromSupplier(() ->
                                    new IllegalArgumentException(
                                            "Invalid author-book mapping request")));
                })

                // Releases the response body because we only care
                // about successful completion of the mapping operation.
                .toBodilessEntity()

                // Discards the ResponseEntity and propagates
                // only successful completion or failure.
                .then();
    }

    public Flux<AuthorDTO> getAuthorsFromBook(Long bookId) {

        return authorWebClient
                .get()
                .uri("/books/{bookId}", bookId)
                .retrieve()

                .onStatus(HttpStatusCode::is4xxClientError, response -> {

                    // Handles HTTP 404 by returning a ResourceNotFoundException.
                    if (response.statusCode().value() == 404)
                        return Mono.just(new ResourceNotFoundException(
                                "Book", bookId.toString()));

                    // For all other HTTP 4xx responses, deserialize the
                    // error response body into our ApiError object.
                    return response.bodyToMono(ApiError.class)

                            // Converts the remote error message into an
                            // IllegalArgumentException.
                            .map(apiError -> new IllegalArgumentException(
                                    apiError.message()))

                            // Provides a default exception if the remote
                            // response does not contain an error body.
                            .switchIfEmpty(Mono.fromSupplier(() ->
                                    new IllegalArgumentException("Invalid request")));
                })
                .bodyToFlux(AuthorDTO.class);
    }

}
