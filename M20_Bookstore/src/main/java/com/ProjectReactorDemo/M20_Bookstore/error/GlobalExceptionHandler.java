package com.ProjectReactorDemo.M20_Bookstore.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Mono;

import java.util.List;

import static reactor.netty.http.HttpConnectionLiveness.log;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public Mono<ResponseEntity<ApiError>> handleResourceNotFound(ResourceNotFoundException ex) {

        ApiError apiError = new ApiError(ex.getMessage(), HttpStatus.NOT_FOUND);

        return Mono.just(new ResponseEntity<>(apiError, HttpStatus.NOT_FOUND));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<ApiError>> handleIllegalArgumentException(IllegalArgumentException ex) {

        ApiError apiError = new ApiError(ex.getMessage(), HttpStatus.BAD_REQUEST);

        return Mono.just(new ResponseEntity<>(apiError, HttpStatus.BAD_REQUEST));
    }

    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<ApiError>> handleConstraintViolation(WebExchangeBindException ex) {

        List<SubError> errors = ex.getFieldErrors().stream()
                .map(suberror -> new SubError(
                        suberror.getField(),
                        suberror.getDefaultMessage()
                ))
                .toList();

        ApiError apiError = new ApiError(errors, "Validation failed", HttpStatus.BAD_REQUEST);

        return Mono.just(ResponseEntity.badRequest().body(apiError));
    }

    @ExceptionHandler(WebClientRequestException.class)
    public Mono<ResponseEntity<ApiError>> handleWebClientRequestException(
            WebClientRequestException ex) {

        log.error("AuthorService communication failed", ex);

        ApiError apiError = new ApiError(
                "Unable to communicate with AuthorService",
                HttpStatus.SERVICE_UNAVAILABLE);

        return Mono.just(ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(apiError));
    }

}
