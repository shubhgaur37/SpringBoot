package com.ProjectReactorDemo.M20_AuthorService.router;

import com.ProjectReactorDemo.M20_AuthorService.error.ApiError;
import com.ProjectReactorDemo.M20_AuthorService.handler.AuthorHandler;
import jakarta.validation.ValidationException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;


@Configuration
public class AuthorRouter {

    @Bean
    RouterFunction<ServerResponse> authorRoutes(AuthorHandler authorHandler) {

        RouterFunction<ServerResponse> routes = RouterFunctions.route()

                // Groups all author-related endpoints under
                // the common parent path "/authors".
                .path("/authors", (builder) -> {
                    builder.GET("", authorHandler::getAllAuthors);

                    builder.GET("/{id}", authorHandler::getAuthorById);

                    builder.POST("", authorHandler::createAuthor);

                    // Handles ValidationException emitted by the reactive pipeline.
                    //
                    // The exception may have been explicitly returned using Mono.error()
                    // or thrown inside a reactive operator such as map() or flatMap().
                    //
                    // In both cases, the router receives a reactive onError signal.
                    builder.onError(ValidationException.class, (error, request) -> {

                        ApiError apiError = new ApiError(
                                error.getMessage(), HttpStatus.BAD_REQUEST);

                        // Recovers from the reactive error by returning HTTP 400.
                        // Since the exception is handled successfully, it does not
                        // propagate to the global WebExceptionHandler.
                        return ServerResponse.badRequest().bodyValue(apiError);
                    });

                    builder.DELETE("/{id}", authorHandler::deleteAuthor)

                            // ROUTER-LEVEL EXCEPTION HANDLING
                            //
                            // onError() allows us to intercept specific
                            // exceptions emitted by the reactive publisher
                            // returned by a HandlerFunction.
                            //
                            // The first argument specifies the exception
                            // class that we want to intercept.
                            //
                            // The second argument is a BiFunction:
                            //
                            // BiFunction<NumberFormatException,
                            //            ServerRequest,
                            //            Mono<ServerResponse>>
                            //
                            // It receives:
                            // 1. The actual exception that occurred.
                            // 2. The incoming ServerRequest.
                            //
                            // It returns a Mono<ServerResponse> containing
                            // the customized HTTP error response.
                            //
                            // IMPORTANT:
                            // Although onError() is chained after DELETE,
                            // it applies to all routes registered within
                            // this nested builder, including GET and POST.
                            //
                            // It is not exclusively associated with DELETE.
                            //
                            // Only NumberFormatException and its subclasses
                            // will be intercepted by this error handler.
                            //
                            // Other exceptions, such as NullPointerException,
                            // database exceptions or custom business
                            // exceptions, will continue propagating unless
                            // handled by another error-handling mechanism.
                            .onError(NumberFormatException.class,
                                    (error, request) -> {

                                        // Recovers from the original error signal
                                        // by returning a successful publisher
                                        // containing an HTTP 400 response.
                                        //
                                        // Although the HTTP status is 400,
                                        // the reactive publisher itself completes
                                        // successfully.
                                        //
                                        // Therefore, the original exception does
                                        // not propagate to the global exception
                                        // handler if this recovery succeeds.
                                        return ServerResponse.badRequest()
//                                                .bodyValue("Only Integer Id's are allowed");
                                                .bodyValue(new ApiError("Only Integer Id's are allowed", HttpStatus.BAD_REQUEST));
                                    });
// Registers the endpoint for retrieving authors as a normal JSON response.
//
// Instead of hardcoding the response MediaType inside the handler,
// the router explicitly supplies APPLICATION_JSON as configuration.
//
// The handler collects all authors before constructing the response.
                    builder.GET("/books/{bookId}", (request ->
                            authorHandler.getAuthorsByBookId(request, MediaType.APPLICATION_JSON)));


// Registers the streaming endpoint using the same generalized handler.
//
// The router supplies TEXT_EVENT_STREAM, allowing the handler
// to preserve the Flux and stream individual author emissions.
//
// No separate handler or service method is required for streaming.
                    builder.GET("/books/{bookId}/stream", (request ->
                            authorHandler.getAuthorsByBookId(request, MediaType.TEXT_EVENT_STREAM)));


                    /*
                     * ==========================================================
                     * KEY LEARNINGS: SEPARATION OF CONCERNS AND ROUTE COMPOSITION
                     * ==========================================================
                     *
                     * 1. SEPARATION OF CONCERNS
                     *
                     *    Router:
                     *        Determines which handler should be invoked and
                     *        supplies route-specific configuration, such as
                     *        the desired response MediaType.
                     *
                     *    Handler:
                     *        Extracts request parameters, invokes the service
                     *        and constructs the HTTP response according to
                     *        the configuration supplied by the router.
                     *
                     *    Service:
                     *        Handles business logic and returns Flux<AuthorDTO>,
                     *        independently of the HTTP response format.
                     *
                     *    Repository:
                     *        Executes the database query and returns Flux<Author>.
                     *
                     *
                     * 2. HANDLER REUSABILITY
                     *
                     *    Both endpoints invoke the same generalized handler:
                     *
                     *        getAuthorsByBookId(ServerRequest, MediaType)
                     *
                     *    The behaviour of the handler is parameterized rather
                     *    than hardcoded.
                     *
                     *    This avoids duplicating request extraction, service
                     *    invocation and other common request-processing logic.
                     *
                     *
                     * 3. WHY USE A LAMBDA INSTEAD OF A METHOD REFERENCE?
                     *
                     *    HandlerFunction expects the following contract:
                     *
                     *        Mono<T> handle(ServerRequest request);
                     *
                     *    However, our generalized handler accepts two arguments:
                     *
                     *        ServerRequest and MediaType.
                     *
                     *    Therefore, we use a lambda that accepts ServerRequest
                     *    and supplies MediaType as an additional argument.
                     *
                     *    The lambda itself still satisfies the HandlerFunction
                     *    functional interface contract:
                     *
                     *        ServerRequest -> Mono<ServerResponse>
                     *
                     *
                     * 4. ADVANTAGE OF THE FUNCTIONAL MODEL
                     *
                     *    The functional model allows us to programmatically
                     *    configure the behaviour of a handler during route
                     *    registration.
                     *
                     *    Multiple routes can reuse the same handler function
                     *    while supplying different configuration parameters.
                     *
                     *    This provides:
                     *
                     *        a. Greater flexibility in endpoint configuration.
                     *        b. Improved handler reusability.
                     *        c. Reduced code duplication.
                     *        d. Explicit separation of architectural concerns.
                     *        e. Centralized routing configuration.
                     *
                     *    Similar behaviour is possible in the annotation-based
                     *    model, but the functional model makes this composition
                     *    more explicit.
                     *
                     *
                     * 5. DEFERRED DECISION-MAKING
                     *
                     *    The repository and service preserve the reactive
                     *    stream by returning Flux.
                     *
                     *    The router determines the desired response format,
                     *    and the handler determines the corresponding
                     *    processing strategy.
                     *
                     *    APPLICATION_JSON  -> Batch processing.
                     *    TEXT_EVENT_STREAM -> Progressive streaming.
                     *
                     *    Both endpoints reuse the same business logic and
                     *    database query while providing different HTTP
                     *    response behaviours.
                     *
                     * ==========================================================
                     */

                    // Creates a new association between an existing author and a book.
                    //
                    // The authorId and bookId are extracted from the URL and used
                    // to construct the composite primary key.
                    //
                    // If the association already exists, the service rejects
                    // the request instead of creating a duplicate mapping.
                    builder.POST("/{authorId}/books/{bookId}",
                            authorHandler::linkBookToAuthor);
                })



                // Constructs the RouterFunction containing the
                // registered routes and their associated filters.
                .build();
        return routes;
    }


//    Composing two router functions to exclusively catch NumberFormatException for DELETE route
/*    @Bean
    RouterFunction<ServerResponse> authorRoutes(AuthorHandler authorHandler) {

        // Builds routes for retrieving and creating authors.
        RouterFunction<ServerResponse> generalRoutes =
                RouterFunctions.route()
                        .GET("/authors", authorHandler::getAllAuthors)
                        .POST("/authors", authorHandler::createAuthor)
                        .build();

        // Builds a separate DELETE route with its own error handler.
        RouterFunction<ServerResponse> deleteRoutes =
                RouterFunctions.route()
                        .DELETE("/authors/{id}", authorHandler::deleteAuthor)
                        .onError(NumberFormatException.class, (error, request) -> {

                            return ServerResponse.badRequest()
                                    .bodyValue("Invalid author ID");
                        })
                        .build();

        // Composes both routing functions.
        return generalRoutes.and(deleteRoutes);
    }*/
}


/*
 * ==========================================================
 * KEY LEARNINGS: FUNCTIONAL EXCEPTION HANDLING
 * ==========================================================
 *
 * 1. ROUTER-LEVEL ERROR HANDLING
 *
 *    The onError() method is conceptually equivalent to
 *    applying onErrorResume() to the reactive publisher
 *    returned by the selected HandlerFunction.
 *
 *    Conceptual implementation:
 *
 *    next.handle(request)
 *        .onErrorResume(NumberFormatException.class,
 *            error -> ServerResponse.badRequest()
 *                .bodyValue("Invalid ID"));
 *
 *    It intercepts a matching reactive error signal and
 *    replaces the failed publisher with a fallback publisher.
 *
 *
 * 2. SCOPE OF onError()
 *
 *    onError() applies to all routes belonging to the
 *    builder on which it is registered.
 *
 *    It does not apply only to the endpoint immediately
 *    preceding it.
 *
 *    Separate route groups can define their own independent
 *    exception-handling behaviour.
 *
 *
 * 3. WHICH EXCEPTIONS WILL onError() INTERCEPT?
 *
 *    It can intercept matching exceptions propagated through
 *    the reactive pipeline, such as exceptions:
 *
 *    a. Returned through Mono.error().
 *
 *    b. Thrown inside map().
 *
 *    c. Thrown inside flatMap().
 *
 *    d. Thrown inside Mono.defer().
 *
 *    e. Emitted by the service or repository layer.
 *
 *    The exception must match the specified exception class
 *    or be a subclass of that class.
 *
 *    In our case:
 *
 *    NumberFormatException  -> Intercepted
 *    NullPointerException   -> Not intercepted
 *    RuntimeException       -> Not intercepted
 *    Database exception     -> Not intercepted
 *    Custom business error  -> Not intercepted
 *
 *
 * 4. SYNCHRONOUS EXCEPTIONS VS REACTIVE ERROR SIGNALS
 *
 *    Consider the following statement inside a handler:
 *
 *    Long id = Long.valueOf(request.pathVariable("id"));
 *
 *    If the ID is invalid, NumberFormatException is thrown.
 *
 *    However, if this statement executes before the handler
 *    returns its reactive publisher, the router's onError()
 *    may not intercept it.
 *
 *    This is because onErrorResume() is attached to the
 *    publisher returned by the handler.
 *
 *    If the handler throws before returning that publisher,
 *    the router-level recovery operator cannot be attached.
 *
 *    Mono.defer() or Mono.fromSupplier() can be used to
 *    convert synchronous exceptions into reactive error
 *    signals.
 *
 *
 * 5. ROUTER-LEVEL VS GLOBAL EXCEPTION HANDLING
 *
 *    Router-level exception handling is scoped to particular
 *    functional routes.
 *
 *    Global exception handling operates at the broader
 *    Spring WebFlux infrastructure level.
 *
 *    For functional endpoints, global exception handling
 *    can be implemented using:
 *
 *    a. WebExceptionHandler
 *
 *    b. ErrorWebExceptionHandler
 *
 *    c. AbstractErrorWebExceptionHandler
 *
 *    Unlike annotation-based controllers, functional
 *    endpoints do not automatically use @ExceptionHandler
 *    methods declared inside @RestControllerAdvice.
 *
 *
 * 6. WHEN DOES CONTROL TRANSFER TO THE GLOBAL HANDLER?
 *
 *    SCENARIO A:
 *
 *    A NumberFormatException is emitted by the service
 *    or handler's reactive pipeline.
 *
 *    Router.onError() intercepts it and returns HTTP 400.
 *
 *    Since the error has been recovered from successfully,
 *    the global exception handler is not invoked for it.
 *
 *
 *    SCENARIO B:
 *
 *    A database exception or an unexpected exception occurs.
 *
 *    Router.onError() does not match the exception type.
 *
 *    The exception continues propagating downstream and
 *    may eventually reach the global exception handler.
 *
 *
 *    SCENARIO C:
 *
 *    Both the router and global exception handler have
 *    been configured to handle NumberFormatException.
 *
 *    If the router successfully handles the exception,
 *    the global exception handler will not receive it.
 *
 *    If the exception bypasses the router-level handler,
 *    the global handler can still intercept it.
 *
 *
 *    SCENARIO D:
 *
 *    The router intercepts an exception but deliberately
 *    propagates it again by returning Mono.error(error).
 *
 *    The exception remains unhandled and continues
 *    propagating to an enclosing error handler.
 *
 *
 *    SCENARIO E:
 *
 *    The exception occurs during HTTP response writing,
 *    for example, while consuming a streaming response body.
 *
 *    The router-level onError() may no longer intercept it
 *    because the ServerResponse has already been produced.
 *
 *    The global exception handler may receive the error,
 *    but if the HTTP response has already been committed,
 *    its status code and headers cannot be replaced.
 *
 *
 * 7. MULTIPLE ERROR HANDLERS
 *
 *    We can register multiple onError() handlers for
 *    different categories of exceptions.
 *
 *    For example:
 *
 *    NumberFormatException       -> HTTP 400
 *    ResourceNotFoundException   -> HTTP 404
 *    AuthorAlreadyExistsException -> HTTP 409
 *
 *    When registering overlapping exception types,
 *    the filter composition order determines which
 *    recovery operator receives the error first.
 *
 *    Spring does not automatically select the most
 *    specific exception handler as @ExceptionHandler does.
 *
 *
 * 8. ERROR HANDLING STRATEGY
 *
 *    SERVICE LAYER:
 *
 *    Generates meaningful business exceptions using
 *    Mono.error() when business rules are violated.
 *
 *
 *    HANDLER LAYER:
 *
 *    Performs request extraction, validation and
 *    constructs normal HTTP responses.
 *
 *
 *    ROUTER LAYER:
 *
 *    Handles exceptions specific to a functional route
 *    or group of related endpoints.
 *
 *
 *    GLOBAL EXCEPTION HANDLER:
 *
 *    Handles shared exceptions and unexpected failures
 *    that remain unhandled by the preceding layers.
 *
 *
 * 9. IMPORTANT REACTOR CONCEPT
 *
 *    Returning an HTTP error response is not the same
 *    as returning a reactive error signal.
 *
 *    ServerResponse.badRequest().bodyValue("Invalid ID")
 *
 *        -> Successful Mono<ServerResponse>
 *        -> HTTP status 400
 *        -> Original reactive error has been recovered from.
 *
 *
 *    Mono.error(exception)
 *
 *        -> Reactive error signal
 *        -> Exception continues propagating.
 *
 *
 * ==========================================================
 */

/*
 * onError() is registered at the builder level,
 * not at the individual endpoint level.
 *
 * All routes registered within the same builder
 * share its error-handling filters, regardless
 * of where onError() appears in the method chain.
 *
 * To configure independent error-handling behaviour,
 * we can create separate RouterFunctions using
 * separate builders and compose them using and().
 *
 * Unhandled exceptions continue propagating towards
 * the global WebExceptionHandler.
 */