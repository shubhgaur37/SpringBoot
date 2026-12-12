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

    // Generic validation method that can validate any DTO
    // containing Jakarta Bean Validation constraints.
    //
    // T represents both the incoming request type and the
    // type of object returned after successful validation.
    public <T> Mono<T> validate(T request) {

        // Evaluates all applicable validation constraints
        // declared on the incoming request object.
        Set<ConstraintViolation<T>> violationSet = validator.validate(request);

        // Checks whether any validation constraints were violated.
        if (!violationSet.isEmpty()) {

            Map<String, String> errors = violationSet.stream()
                    .collect(Collectors.toMap(

                            // First lambda: Extracts the invalid
                            // field/property path as the map key.
                            violation -> violation.getPropertyPath().toString(),

                            // Second lambda: Extracts the validation
                            // error message as the map value.
                            violation -> violation.getMessage(),

                            // Third lambda: Handles duplicate keys.
                            //
                            // A field may violate multiple constraints.
                            // Since a Map cannot contain duplicate keys,
                            // combine the existing and new error messages.
                            //
                            // This lambda implements BinaryOperator<String>,
                            // accepting two Strings and returning one String.
                            (existing, replacement) -> existing + ", " + replacement
                    ));

            // Returns a reactive error signal when validation fails.
            //
            // Subsequent operations in the reactive pipeline
            // will be skipped unless the error is recovered from.
            return Mono.error(new ValidationException(errors.toString()));
        }

        // Validation succeeded.
        // Propagates the original request object without modifying it.
        return Mono.just(request);
    }

    /*
     * ==========================================================
     * KEY LEARNINGS: GENERIC REQUEST VALIDATION
     * ==========================================================
     *
     * 1. EXPLICIT VALIDATION IN THE FUNCTIONAL MODEL
     *
     *    Unlike the annotation-based model, where @Valid
     *    automatically triggers Bean Validation, functional
     *    endpoints require explicit invocation of a Validator.
     *
     *    Instead of duplicating validation logic across multiple
     *    handlers, we encapsulate it in a reusable component
     *    called RequestValidator.
     *
     *
     * 2. GENERICS AND REUSABILITY
     *
     *    public <T> Mono<T> validate(T request)
     *
     *    Generics allow the same validator to validate different
     *    DTO types while preserving their original type.
     *
     *    AuthorDTO     -> Mono<AuthorDTO>
     *    BookDTO       -> Mono<BookDTO>
     *    AuthorBookDTO -> Mono<AuthorBookDTO>
     *
     *    Successful validation returns Mono.just(request),
     *    propagating the original request object downstream
     *    without modifying it.
     *
     *
     * 3. EXCEPTION HANDLING WITHIN THE REACTIVE PIPELINE
     *
     *    It is not mandatory to use Mono.error() for every
     *    exception in a reactive application.
     *
     *    Exceptions thrown inside reactive operators such as
     *    map() and flatMap() are captured by Reactor and
     *    converted into reactive onError signals.
     *
     *    Since RequestValidator.validate() is invoked inside
     *    flatMap(), both approaches are valid:
     *
     *        throw new ValidationException(message);
     *
     *        return Mono.error(new ValidationException(message));
     *
     *    The important distinction is whether the exception
     *    occurs during pipeline construction or execution.
     *
     *    An exception thrown before returning the publisher
     *    may bypass router-level reactive error handling,
     *    whereas an exception thrown inside flatMap() can
     *    be intercepted by the router's onError() mechanism.
     *
     *    If validation fails, subsequent operations such as
     *    service invocation and database insertion are skipped.
     *
     *
     * 4. SYNCHRONOUS VALIDATION WITHIN A REACTIVE PIPELINE
     *
     *    validator.validate(request) is a synchronous operation.
     *
     *    Returning Mono<T> does not automatically make the
     *    validation operation asynchronous or introduce a
     *    separate thread.
     *
     *    However, invoking validate() inside flatMap() defers
     *    its execution until the upstream publisher emits
     *    the deserialized request object.
     *
     *    This brings validation and its exception propagation
     *    under Reactor's execution and error-handling mechanisms.
     *
     *    No additional Mono.defer() or Mono.fromSupplier()
     *    is required in this context.
     *
     *
     * 5. SEPARATION OF CONCERNS
     *
     *    HANDLER:
     *        Deserializes the incoming request and delegates
     *        validation to RequestValidator.
     *
     *    REQUEST VALIDATOR:
     *        Evaluates Bean Validation constraints and reports
     *        validation failures.
     *
     *    SERVICE:
     *        Performs business logic and business-level validation.
     *
     *    ROUTER / GLOBAL EXCEPTION HANDLER:
     *        Determines how validation exceptions should be
     *        represented as HTTP error responses.
     *
     *    RequestValidator has no dependency on ServerRequest,
     *    ServerResponse, RouterFunction or HTTP status codes.
     *
     *    This keeps validation independent of the web layer
     *    and allows the component to be reused elsewhere.
     *
     *
     * 6. ROUTER-LEVEL VS GLOBAL EXCEPTION HANDLING
     *
     *    If the router's onError() handler intercepts the
     *    ValidationException and successfully constructs an
     *    HTTP error response, the original exception does not
     *    propagate to the global exception handler.
     *
     *    If the router does not handle the exception, or
     *    deliberately propagates it using Mono.error(error),
     *    the exception continues towards the global
     *    WebExceptionHandler, unless handled elsewhere.
     *
     *
     * 7. ADVANTAGES OF THIS DESIGN
     *
     *    - Separation of concerns.
     *    - Code reusability.
     *    - Centralized validation logic.
     *    - Compile-time type safety through generics.
     *    - Consistent validation behaviour across handlers.
     *    - Independence from the HTTP layer.
     *    - Integration with reactive exception handling.
     *
     * ==========================================================
     */
}