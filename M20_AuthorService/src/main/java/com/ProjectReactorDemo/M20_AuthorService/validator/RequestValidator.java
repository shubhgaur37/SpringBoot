package com.ProjectReactorDemo.M20_AuthorService.validator;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class RequestValidator {

    private final Validator validator;

    public <T> Mono<T> validate(T request) {

        Set<ConstraintViolation<T>> violationSet = validator.validate(request);

        if (!violationSet.isEmpty()) {

            Map<String, String> errors = violationSet.stream()
                    .collect(Collectors.toMap(

                            violation -> violation.getPropertyPath().toString(),

                            violation -> violation.getMessage(),

                            (existing, replacement) -> existing + ", " + replacement
                    ));

            return Mono.error(new ValidationException(errors.toString()));
        }

        return Mono.just(request);
    }

}
