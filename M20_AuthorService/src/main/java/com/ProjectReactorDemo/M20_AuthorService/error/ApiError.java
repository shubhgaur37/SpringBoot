package com.ProjectReactorDemo.M20_AuthorService.error;

import org.springframework.http.HttpStatus;

public record ApiError(
        String message,
        HttpStatus httpStatus
) {
}
