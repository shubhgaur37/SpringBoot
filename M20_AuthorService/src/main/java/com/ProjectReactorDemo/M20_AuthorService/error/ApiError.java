package com.ProjectReactorDemo.M20_AuthorService.error;

import org.springframework.http.HttpStatus;

import java.util.List;

public record ApiError (
        String message,
        HttpStatus httpStatus
){
}

