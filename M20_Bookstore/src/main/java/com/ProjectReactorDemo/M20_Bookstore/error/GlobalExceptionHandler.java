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

// Registers global exception handlers for REST controllers.
//
// Spring WebFlux handles exceptions propagated through reactive
// pipelines and invokes the appropriate @ExceptionHandler.
@RestControllerAdvice
public class GlobalExceptionHandler {

    // Handles ResourceNotFoundException propagated through the reactive
    // pipeline returned by the controller.
    //
    // For example, when findById() completes empty, switchIfEmpty()
    // subscribes to Mono.error(ResourceNotFoundException).
    //
    // The resulting onError signal propagates downstream to Spring
    // WebFlux, which invokes this exception handler.
    @ExceptionHandler(ResourceNotFoundException.class)
    public Mono<ResponseEntity<ApiError>> handleResourceNotFound(ResourceNotFoundException ex) {

        // Constructs the API error response using the exception message
        // and the corresponding HTTP status.
        ApiError apiError = new ApiError(ex.getMessage(), HttpStatus.NOT_FOUND);

        // Returns a publisher containing the HTTP error response.
        //
        // Spring WebFlux automatically subscribes to this publisher
        // and sends the emitted ResponseEntity to the client.
        //
        // Mono.just() emits a normal value, not an error signal.
        // The original reactive error is now translated into
        // an HTTP 404 response.
        //
        // Since constructing the response is a synchronous operation,
        // returning ResponseEntity<ApiError> directly would also be valid.
        return Mono.just(new ResponseEntity<>(apiError, HttpStatus.NOT_FOUND));
    }


    // Handles IllegalArgumentException propagated through the reactive
    // pipeline, typically due to invalid arguments or business rules.
    //
    // For example, in createBook(), if a book with the given title
    // already exists, flatMap() returns:
    //
    // Mono.error(new IllegalArgumentException("Book already exists!"))
    //
    // flatMap() internally subscribes to this publisher, causing
    // the error signal to propagate downstream to Spring WebFlux.
    //
    // Spring WebFlux then invokes this exception handler.
    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<ApiError>> handleIllegalArgumentException(IllegalArgumentException ex) {

        // Converts the exception into a structured HTTP 400 response.
        ApiError apiError = new ApiError(ex.getMessage(), HttpStatus.BAD_REQUEST);

        // Spring WebFlux subscribes to the returned Mono
        // and sends the error response to the client.
        return Mono.just(new ResponseEntity<>(apiError, HttpStatus.BAD_REQUEST));
    }


    // Handles request body binding and validation failures in Spring WebFlux.
    //
    // Spring MVC equivalent:
    // MethodArgumentNotValidException
    //
    // Spring MVC:
    // org.springframework.web.bind.MethodArgumentNotValidException
    //
    // Spring WebFlux:
    // org.springframework.web.bind.support.WebExchangeBindException
    //
    // When @Valid is used with @RequestBody BookDTO, Spring WebFlux
    // first deserializes the JSON request into a BookDTO using Jackson.
    //
    // It then validates the DTO against constraints such as
    // @NotBlank, @NotNull, @Positive, etc.
    //
    // If validation fails, WebFlux propagates a WebExchangeBindException
    // containing the validation errors.
    //
    // Since our controller accepts a non-reactive BookDTO parameter,
    // validation occurs before the controller method is invoked.
    // Therefore, the service and repository methods are not executed.
    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<ApiError>> handleConstraintViolation(WebExchangeBindException ex) {

        // Retrieves all field-level validation errors.
        //
        // Each FieldError contains information such as the field name,
        // rejected value and corresponding validation error message.
        List<SubError> errors = ex.getFieldErrors().stream()

                // Converts Spring's FieldError into our custom SubError.
                //
                // This is a synchronous, in-memory transformation.
                // Therefore, a normal Java Stream is sufficient.
                //
                // Not every operation inside a reactive application
                // needs to use Mono or Flux.
                .map(suberror -> new SubError(
                        suberror.getField(),
                        suberror.getDefaultMessage()
                ))
                .toList();

        // Constructs a structured API error response containing
        // the individual field-level validation errors.
        ApiError apiError = new ApiError(errors, "Validation failed", HttpStatus.BAD_REQUEST);

        // Returns a publisher containing the HTTP 400 response.
        // Spring WebFlux manages the subscription and serialization.
        return Mono.just(ResponseEntity.badRequest().body(apiError));
    }

    // Handles request-level failures that occur during HTTP
// communication with a remote microservice.
//
// Examples include connection refusal, connection timeout
// and network connectivity failures.
//
// Unlike WebClientResponseException, an HTTP error response
// may not be available from the remote server.
    @ExceptionHandler(WebClientRequestException.class)
    public Mono<ResponseEntity<ApiError>> handleWebClientRequestException(
            WebClientRequestException ex) {

        // Logs the request failure along with its underlying cause.
        log.error("AuthorService communication failed", ex);

        ApiError apiError = new ApiError(
                "Unable to communicate with AuthorService",
                HttpStatus.SERVICE_UNAVAILABLE);

        return Mono.just(ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(apiError));
    }

    /*
     * ==========================================================
     * KEY LEARNINGS: WEBCLIENT GLOBAL EXCEPTION HANDLING
     * ==========================================================
     *
     * 1. WebClientResponseException:
     *
     *    Represents an HTTP error response received from
     *    a remote server.
     *
     *    Contains the HTTP status, response headers and
     *    response body.
     *
     *
     * 2. WebClientRequestException:
     *
     *    Represents a failure during HTTP request execution,
     *    such as connection refusal or network failure.
     *
     *    Contains request information and the underlying cause.
     *
     *
     * 3. onStatus() and defaultStatusHandler():
     *
     *    These methods handle HTTP response status codes.
     *
     *    They cannot handle connection failures where no
     *    HTTP response is received.
     *
     *
     * 4. GlobalExceptionHandler:
     *
     *    Handles exceptions propagated through the reactive
     *    pipeline returned by the controller.
     *
     *    Converts exceptions into standardized HTTP responses.
     *
     *
     * 5. SEPARATION OF RESPONSIBILITIES:
     *
     *    onStatus():
     *        Request-specific exception generation.
     *
     *    defaultStatusHandler():
     *        Centralized HTTP status-based exception generation.
     *
     *    doOnError():
     *        Logging and other side effects.
     *
     *    onErrorResume():
     *        Recovery using an alternative publisher.
     *
     *    retryWhen():
     *        Conditional retry of failed operations.
     *
     *    @ExceptionHandler:
     *        Final exception-to-HTTP-response conversion.
     *
     *
     * 6. ERROR PROPAGATION:
     *
     *    If an exception is not recovered from within the
     *    reactive pipeline, it propagates to Spring WebFlux.
     *
     *    Spring then invokes the matching @ExceptionHandler,
     *    provided the response has not already been committed.
     *
     *
     * 7. TRANSACTION MANAGEMENT:
     *
     *    A WebClient exception propagating through a transactional
     *    service method can trigger local database rollback.
     *
     *    GlobalExceptionHandler subsequently converts the
     *    propagated exception into an HTTP error response.
     *
     *    Returning a normal ResponseEntity from the exception
     *    handler does not undo the rollback.
     *
     * ==========================================================
     */
}


/*
 * KEY LEARNINGS: REACTIVE GLOBAL EXCEPTION HANDLING
 *
 * 1. COMPLETE EXECUTION FLOW:
 *
 *    Client sends GET /books/999
 *                 |
 *                 v
 *    BookController returns Mono<ResponseEntity<BookDTO>>
 *                 |
 *                 v
 *    Spring WebFlux subscribes to the returned publisher
 *                 |
 *                 v
 *    bookRepository.findById(999)
 *                 |
 *                 v
 *    Database query returns no matching record
 *                 |
 *                 v
 *    Upstream publisher completes empty
 *                 |
 *                 v
 *    switchIfEmpty() subscribes to Mono.error()
 *                 |
 *                 v
 *    onError(ResourceNotFoundException)
 *                 |
 *                 v
 *    Subsequent map() operations are skipped
 *                 |
 *                 v
 *    Error signal propagates to Spring WebFlux
 *                 |
 *                 v
 *    WebFlux invokes the matching @ExceptionHandler
 *                 |
 *                 v
 *    Exception handler returns Mono<ResponseEntity<ApiError>>
 *                 |
 *                 v
 *    Spring WebFlux subscribes to the returned Mono
 *                 |
 *                 v
 *    Client receives HTTP 404 with the JSON error response
 *
 *
 * 2. Mono.error() VS Mono.just():
 *
 *    Mono.error(exception):
 *
 *    Creates a publisher that emits an onError signal upon
 *    subscription instead of emitting a normal value.
 *
 *    An onError signal is terminal. The original publisher
 *    cannot continue emitting values after an error.
 *
 *
 *    Mono.just(response):
 *
 *    Creates a publisher that emits the response through an
 *    onNext signal, followed by an onComplete signal.
 *
 *    Although the ResponseEntity contains an HTTP error status,
 *    it is still a normal value from Reactor's perspective.
 *
 *    An HTTP error response and a reactive error signal
 *    are two different concepts.
 *
 *
 * 3. WHO MANAGES THE SUBSCRIPTIONS?
 *
 *    Controller publisher:
 *        Spring WebFlux.
 *
 *    Alternative publisher inside switchIfEmpty():
 *        switchIfEmpty() operator.
 *
 *    Inner publisher returned from flatMap():
 *        flatMap() operator.
 *
 *    Fallback publisher returned from onErrorResume():
 *        onErrorResume() operator.
 *
 *    Publisher returned from @ExceptionHandler:
 *        Spring WebFlux.
 *
 *    Publisher returned from map():
 *        No automatic inner subscription.
 *
 *    flatMap() is not the only mechanism that subscribes
 *    to another publisher.
 *
 *    Different reactive operators manage subscriptions
 *    according to their respective execution conditions.
 *
 *
 * 4. TRADITIONAL TRY-CATCH VS REACTIVE ERROR HANDLING:
 *
 *    Reactive pipelines are generally lazy.
 *    Their execution begins upon subscription.
 *
 *    A traditional try-catch surrounding pipeline assembly
 *    cannot catch error signals emitted during later execution.
 *
 *    Similarly, surrounding subscribe() with try-catch is not
 *    a substitute for reactive error handling because reactive
 *    failures are delivered through onError signals rather than
 *    necessarily being thrown to the calling method.
 *
 *    Reactor provides operators such as:
 *
 *    onErrorResume() -> Recovers using an alternative publisher.
 *    onErrorReturn() -> Recovers using an alternative value.
 *    onErrorMap()    -> Transforms the propagated exception.
 *    doOnError()     -> Performs a side effect without recovery.
 *
 *    In our implementation, we intentionally allow the error
 *    to propagate to Spring WebFlux so that it can be handled
 *    centrally by GlobalExceptionHandler.
 *
 *
 * 5. IMPORTANT DISTINCTION:
 *
 *    Mono.error():
 *        Determines which exception is propagated.
 *
 *    @ExceptionHandler:
 *        Determines how the exception is handled.
 *
 *    ResponseEntity:
 *        Determines the HTTP status and response body.
 *
 *    Spring WebFlux:
 *        Manages subscriptions, error signal handling,
 *        response serialization and HTTP response delivery.
 *
 *    Global exception handling can replace the response only
 *    if the HTTP response has not already been committed.
 *
 *    This is particularly important for streaming endpoints.
 *
 *
 * 6. BUSINESS LOGIC VALIDATION:
 *
 *    Business logic validation refers to constraints defined
 *    by the application's business requirements.
 *
 *    Example:
 *
 *    A book with the same title must not already exist.
 *
 *    bookRepository.existsByTitle(bookRequest.getTitle())
 *            .flatMap(exists -> {
 *                if (exists)
 *                    return Mono.error(
 *                        new IllegalArgumentException(
 *                            "Book already exists!"));
 *
 *                return bookRepository.save(book);
 *            });
 *
 *    Execution flow:
 *
 *    Check whether the book exists
 *                 |
 *                 v
 *    Database emits true
 *                 |
 *                 v
 *    flatMap() returns Mono.error()
 *                 |
 *                 v
 *    flatMap() subscribes to the returned publisher
 *                 |
 *                 v
 *    onError(IllegalArgumentException)
 *                 |
 *                 v
 *    Subsequent operations are skipped
 *                 |
 *                 v
 *    Spring WebFlux receives the error signal
 *                 |
 *                 v
 *    handleIllegalArgumentException()
 *                 |
 *                 v
 *    HTTP 400 Bad Request
 *
 *    Unlike DTO validation, business logic validation may
 *    require database queries or external API calls.
 *
 *    Therefore, business validation may be performed
 *    within the reactive service-layer pipeline.
 *
 *
 * 7. REQUEST BODY VALIDATION:
 *
 *    Request body validation ensures that incoming request
 *    fields satisfy the constraints defined in the DTO.
 *
 *    Example:
 *
 *    @NotBlank(message = "Title cannot be empty")
 *    String title;
 *
 *    @NotBlank(message = "Author cannot be empty")
 *    String author;
 *
 *    @NotNull(message = "Price is required")
 *    @Positive(message = "Price must be greater than zero")
 *    Double price;
 *
 *
 *    @RequestBody:
 *
 *    Instructs Spring to deserialize the HTTP request body
 *    into the corresponding Java object using a message reader.
 *    For JSON requests, Jackson performs the deserialization.
 *
 *
 *    @Valid:
 *
 *    Instructs Spring to validate the deserialized object
 *    against its Bean Validation constraints.
 *
 *
 *    Controller example:
 *
 *    @PostMapping
 *    Mono<ResponseEntity<BookDTO>> createBook(
 *            @Valid @RequestBody BookDTO bookRequest) {
 *
 *        return bookService.createBook(bookRequest)
 *                .map(bookDTO -> ResponseEntity
 *                        .status(HttpStatus.CREATED)
 *                        .body(bookDTO));
 *    }
 *
 *
 * 8. REQUEST VALIDATION: SPRING MVC VS SPRING WEBFLUX:
 *
 *    Both Spring MVC and Spring WebFlux support Jakarta
 *    Bean Validation annotations such as:
 *
 *    @Valid
 *    @NotNull
 *    @NotBlank
 *    @Positive
 *    @Size
 *    @Min
 *    @Max
 *
 *    However, they use different exceptions to represent
 *    request body DTO validation failures.
 *
 *
 *    SPRING MVC:
 *
 *    MethodArgumentNotValidException
 *
 *    Import:
 *
 *    org.springframework.web.bind.MethodArgumentNotValidException
 *
 *    Spring MVC validates the request object during controller
 *    method argument resolution.
 *
 *    If validation fails, MethodArgumentNotValidException
 *    is raised and handled by the matching exception handler.
 *
 *
 *    SPRING WEBFLUX:
 *
 *    WebExchangeBindException
 *
 *    Import:
 *
 *    org.springframework.web.bind.support.WebExchangeBindException
 *
 *    Spring WebFlux performs request body decoding and
 *    validation within its reactive argument-resolution pipeline.
 *
 *    If validation fails, WebExchangeBindException is
 *    propagated through the reactive error-handling mechanism.
 *
 *
 *    BOTH EXCEPTIONS PROVIDE:
 *
 *    - Information about validation failures.
 *    - Field names associated with validation errors.
 *    - Rejected field values.
 *    - Default validation error messages.
 *    - Access to binding and validation results.
 *
 *    Both can be handled using @RestControllerAdvice
 *    and @ExceptionHandler.
 *
 *
 * 9. REQUEST BODY VALIDATION EXECUTION FLOW:
 *
 *    Client sends POST /books
 *                 |
 *                 v
 *    Spring WebFlux reads the request body
 *                 |
 *                 v
 *    Jackson deserializes JSON into BookDTO
 *                 |
 *                 v
 *    Bean Validation triggered by @Valid
 *                 |
 *                 v
 *    Evaluate constraints on DTO fields
 *                 |
 *          +------+------+
 *          |             |
 *        Valid         Invalid
 *          |             |
 *          v             v
 *    Controller     WebExchangeBindException
 *          |             |
 *          v             v
 *       Service     GlobalExceptionHandler
 *          |             |
 *          v             v
 *      Repository   HTTP 400 Bad Request
 *
 *    IMPORTANT:
 *
 *    When using @Valid @RequestBody BookDTO, validation
 *    occurs before the controller method is invoked.
 *
 *    If validation fails, neither the controller method,
 *    service method nor repository method is executed.
 *
 *    Therefore, invalid request data is rejected before
 *    unnecessary database operations are performed.
 *
 *    If the controller instead accepts Mono<BookDTO>,
 *    validation failures can be propagated through that Mono
 *    after the controller method has been invoked.
 *
 *
 * 10. EXTRACTING INDIVIDUAL VALIDATION ERRORS:
 *
 *     WebExchangeBindException contains the binding and
 *     validation results associated with the request object.
 *
 *     ex.getFieldErrors()
 *
 *     Returns a List<FieldError> containing the individual
 *     field-level validation failures.
 *
 *     Each FieldError provides methods such as:
 *
 *     getField():
 *         Returns the name of the invalid field.
 *
 *     getDefaultMessage():
 *         Returns the corresponding validation error message.
 *
 *     getRejectedValue():
 *         Returns the value that failed validation.
 *
 *
 *     Example:
 *
 *     Incoming request:
 *
 *     {
 *         "title": "",
 *         "author": "",
 *         "price": -100
 *     }
 *
 *     Validation errors:
 *
 *     title  -> Title cannot be empty.
 *     author -> Author cannot be empty.
 *     price  -> Price must be greater than zero.
 *
 *     We transform these FieldError objects into our custom
 *     SubError objects and include them in the ApiError response.
 *
 *     getFieldErrors() retrieves field-level errors only.
 *     Class-level validation errors can be retrieved using
 *     getGlobalErrors().
 *
 *
 * 11. JAVA STREAM VS REACTIVE STREAM:
 *
 *     In our exception handler, we use:
 *
 *     ex.getFieldErrors().stream()
 *             .map(suberror -> new SubError(
 *                     suberror.getField(),
 *                     suberror.getDefaultMessage()))
 *             .toList();
 *
 *     The validation errors are already available in memory.
 *
 *     We are simply transforming one Java object into another.
 *     There are no asynchronous database or network operations.
 *
 *     Therefore, using a regular Java Stream is sufficient.
 *
 *     There is no need to unnecessarily convert the List
 *     into a Flux and subsequently collect it back into a List.
 *
 *     Not every operation inside a reactive application
 *     needs to return a reactive publisher.
 *
 *
 * 12. REQUEST VALIDATION VS BUSINESS LOGIC VALIDATION:
 *
 *     REQUEST VALIDATION:
 *
 *     - Validates the structure and values of incoming data.
 *     - Uses Bean Validation annotations.
 *     - Triggered using @Valid.
 *     - Generally occurs before business logic execution.
 *     - WebExchangeBindException in Spring WebFlux.
 *     - MethodArgumentNotValidException in Spring MVC.
 *
 *
 *     BUSINESS LOGIC VALIDATION:
 *
 *     - Validates application-specific business requirements.
 *     - Generally performed in the service layer.
 *     - May require database queries or external API calls.
 *     - Can propagate custom exceptions or
 *       IllegalArgumentException through Mono.error().
 *
 *
 *     Example:
 *
 *     Empty book title:
 *         Request validation.
 *
 *     Negative book price:
 *         Request validation.
 *
 *     Book title already exists in the database:
 *         Business logic validation.
 *
 *     Requested book does not exist:
 *         ResourceNotFoundException.
 *
 *
 * 13. RETURNING MONO FROM EXCEPTION HANDLERS:
 *
 *     Spring WebFlux supports both synchronous and reactive
 *     return types from exception handler methods.
 *
 *     ResponseEntity<ApiError>
 *
 *     OR
 *
 *     Mono<ResponseEntity<ApiError>>
 *
 *     Both are valid.
 *
 *     Constructing an ApiError and ResponseEntity is a
 *     synchronous, in-memory operation.
 *
 *     Wrapping the ResponseEntity inside Mono.just() does not
 *     make the operation asynchronous or introduce multithreading.
 *
 *     We use Mono<ResponseEntity<ApiError>> here to maintain
 *     consistency with our reactive controller return types.
 *
 *     Spring WebFlux manages the necessary subscriptions.
 *
 *
 * 14. OTHER VALIDATION EXCEPTIONS:
 *
 *     WebExchangeBindException handles individual object
 *     binding and validation failures.
 *
 *     However, direct constraints on controller method
 *     parameters may trigger method-level validation.
 *
 *     Example:
 *
 *     @PathVariable @Positive Long bookId
 *
 *     Such validation failures may produce:
 *
 *     HandlerMethodValidationException
 *
 *     This exception is supported in both modern Spring MVC
 *     and Spring WebFlux.
 *
 *     Malformed JSON is a deserialization failure rather than
 *     a Bean Validation failure.
 *
 *     Spring MVC:
 *         HttpMessageNotReadableException
 *
 *     Spring WebFlux:
 *         Typically ServerWebInputException
 *
 *     These exceptions require separate handling if we want
 *     to provide a consistent custom API error response.
 *
 */