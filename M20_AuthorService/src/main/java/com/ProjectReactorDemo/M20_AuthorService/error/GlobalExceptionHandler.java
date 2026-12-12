package com.ProjectReactorDemo.M20_AuthorService.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import reactor.core.publisher.Mono;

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
}
