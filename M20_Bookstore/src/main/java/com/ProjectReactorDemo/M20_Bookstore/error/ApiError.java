package com.ProjectReactorDemo.M20_Bookstore.error;

import org.springframework.http.HttpStatus;

import java.util.List;

public record ApiError(
        List<SubError> errors,
        String message,
        HttpStatus httpStatus
) {
    public ApiError(String message, HttpStatus status) {
        this(List.of(), message, status);
    }
}

record SubError(String fieldName, String error) {

}
