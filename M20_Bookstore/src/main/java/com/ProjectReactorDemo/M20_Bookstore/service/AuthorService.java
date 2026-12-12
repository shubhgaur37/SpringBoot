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

    public Mono<AuthorDTO> createAuthor(AuthorDTO authorDTO) {

        return authorWebClient
                .post()
                .uri("")
                .bodyValue(authorDTO)
                .retrieve()
                .bodyToMono(AuthorDTO.class)
                // Timeout applies per attempt because retry resubscribes upstream.
                .timeout(Duration.ofSeconds(2))
                .retryWhen(Retry.backoff(2, Duration.ofMillis(300))
                        .filter(ex -> ex instanceof TimeoutException)
                        .doBeforeRetry(signal ->
                                log.info("Retry attempt {} for Author: {}",
                                        signal.totalRetries() + 1,
                                        authorDTO))
                        .onRetryExhaustedThrow((spec, signal) ->
                                new RuntimeException(
                                        "Author Service Down after max retries of 2",
                                        signal.failure())))
                .doOnError(WebClientResponseException.class, error -> {

                    System.out.println(error.getStatusCode());

                    System.out.println(error.getResponseBodyAsString());
                });

    }

    public Mono<Void> linkBookToAuthor(Long authorId, Long bookId) {

        return authorWebClient
                .post()
                .uri("/{authorId}/books/{bookId}", authorId, bookId)
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, response -> {

                    if (response.statusCode().value() == 404)
                        return Mono.just(new ResourceNotFoundException(
                                "Author", authorId.toString()));

                    return response.bodyToMono(ApiError.class)
                            .map(apiError -> new IllegalArgumentException(
                                    apiError.message()))
                            .switchIfEmpty(Mono.fromSupplier(() ->
                                    new IllegalArgumentException(
                                            "Invalid author-book mapping request")));
                })
                .toBodilessEntity()
                .then();
    }

    public Flux<AuthorDTO> getAuthorsFromBook(Long bookId) {

        return authorWebClient
                .get()
                .uri("/books/{bookId}", bookId)
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, response -> {

                    if (response.statusCode().value() == 404)
                        return Mono.just(new ResourceNotFoundException(
                                "Book", bookId.toString()));

                    return response.bodyToMono(ApiError.class)
                            .map(apiError -> new IllegalArgumentException(
                                    apiError.message()))
                            .switchIfEmpty(Mono.fromSupplier(() ->
                                    new IllegalArgumentException("Invalid request")));
                })
                .bodyToFlux(AuthorDTO.class);
    }

}
