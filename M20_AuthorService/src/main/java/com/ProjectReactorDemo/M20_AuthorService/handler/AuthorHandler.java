package com.ProjectReactorDemo.M20_AuthorService.handler;

import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorBookDTO;
import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_AuthorService.entity.Author;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBook;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBookId;
import com.ProjectReactorDemo.M20_AuthorService.repository.AuthorBookRepository;
import com.ProjectReactorDemo.M20_AuthorService.service.AuthorService;
import com.ProjectReactorDemo.M20_AuthorService.validator.RequestValidator;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

@Component
@RequiredArgsConstructor
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
public class AuthorHandler {

    AuthorService authorService;
    // our own implementation of validator
    RequestValidator validator;


    public Mono<ServerResponse> getAuthorById(ServerRequest request) {

        // Unlike the annotation-based model, we explicitly extract
        // the path variable from the incoming ServerRequest.
        //
        // pathVariable() returns a String, which must be converted
        // into a Long before invoking the service layer.
        return Mono.just(request.pathVariable("id"))

                // Performs the String-to-Long conversion inside
                // the reactive pipeline.
                //
                // If Long.valueOf() throws a NumberFormatException,
                // Reactor captures it and converts it into an onError signal.
                //
                // This allows the router-level onError() handler
                // to intercept the exception.
                .map(id -> Long.valueOf(id))

                // getAuthorById() returns Mono<AuthorDTO>.
                //
                // flatMap() is required because the service method
                // returns another reactive publisher.
                //
                // It internally subscribes to the returned publisher
                // and propagates its emitted value or error downstream.
                .flatMap(id -> authorService.getAuthorById(id))

                // ServerResponse.ok().bodyValue() returns
                // Mono<ServerResponse>, not ServerResponse.
                //
                // Therefore, flatMap() is required to compose
                // the inner publisher and avoid creating
                // Mono<Mono<ServerResponse>>.
                .flatMap((authorDTO) -> ServerResponse.ok()
                        .bodyValue(authorDTO));
    }


    /*
     * ==========================================================
     * KEY LEARNINGS: REACTIVE PIPELINE AND EXCEPTION HANDLING
     * ==========================================================
     *
     * 1. WHY PERFORM THE CONVERSION INSIDE THE REACTIVE PIPELINE?
     *
     *    Consider our previous implementation:
     *
     *    Long id = Long.valueOf(request.pathVariable("id"));
     *
     *    return authorService.getAuthorById(id)
     *            .flatMap(...);
     *
     *    If the incoming ID is invalid, Long.valueOf() throws
     *    a NumberFormatException before the handler returns
     *    its reactive publisher.
     *
     *    Consequently, the router-level onError() operator
     *    cannot be attached to the handler's publisher.
     *
     *    The exception bypasses router-level error handling
     *    and propagates to the global WebExceptionHandler.
     *
     *
     * 2. PERFORMING THE CONVERSION INSIDE map()
     *
     *    Mono.just(request.pathVariable("id"))
     *        .map(id -> Long.valueOf(id))
     *
     *    The conversion is now performed inside a reactive
     *    operator rather than during pipeline construction.
     *
     *    The lambda inside map() executes upon receiving
     *    the upstream value after subscription.
     *
     *    If Long.valueOf() throws an exception, Reactor
     *    captures it and converts it into an onError signal.
     *
     *    The router-level error handler can now intercept
     *    the NumberFormatException.
     *
     *
     * 3. HOW ROUTER-LEVEL onError() WORKS
     *
     *    The router's onError() mechanism is conceptually
     *    implemented using Reactor's onErrorResume().
     *
     *    next.handle(request)
     *        .onErrorResume(NumberFormatException.class,
     *            error -> ServerResponse.badRequest()
     *                .bodyValue("Invalid author ID"));
     *
     *    The handler must first return its publisher before
     *    the router can attach the recovery operator.
     *
     *    Performing potentially failing operations inside
     *    the reactive pipeline ensures that their exceptions
     *    can participate in this error-handling mechanism.
     *
     *
     * 4. EXCEPTION PROPAGATION
     *
     *    EXCEPTION OUTSIDE THE REACTIVE PIPELINE:
     *
     *        Handler method invoked
     *                  |
     *        Long.valueOf("abc")
     *                  |
     *        NumberFormatException thrown
     *                  |
     *        Handler fails to return its publisher
     *                  |
     *        Router-level onError() bypassed
     *                  |
     *        Global WebExceptionHandler
     *
     *
     *    EXCEPTION INSIDE THE REACTIVE PIPELINE:
     *
     *        Handler method invoked
     *                  |
     *        Mono<ServerResponse> returned
     *                  |
     *        Router attaches onErrorResume()
     *                  |
     *        WebFlux manages subscription
     *                  |
     *        map() executes Long.valueOf("abc")
     *                  |
     *        NumberFormatException
     *                  |
     *        Reactive onError signal
     *                  |
     *        Router-level onError() intercepts the error
     *                  |
     *        HTTP 400 BAD REQUEST
     *
     *
     * 5. INTERACTION WITH GLOBAL EXCEPTION HANDLING
     *
     *    If the router successfully handles the exception
     *    by returning a customized HTTP response, the global
     *    exception handler is not invoked for that exception.
     *
     *    If the router does not handle the exception type,
     *    or deliberately returns Mono.error(error), the
     *    error continues propagating towards the global
     *    WebExceptionHandler.
     *
     *    This allows us to selectively handle route-specific
     *    exceptions locally while centralizing common and
     *    unexpected exceptions globally.
     *
     *
     * 6. SUBSCRIPTION MANAGEMENT
     *
     *    We do not explicitly call subscribe() anywhere
     *    inside this handler.
     *
     *    Spring WebFlux manages the subscription to the
     *    overall HTTP request-processing pipeline.
     *
     *    map() performs synchronous value transformations.
     *
     *    flatMap() composes and manages the consumption of
     *    inner reactive publishers.
     *
     *    We are responsible for constructing the pipeline,
     *    while Spring WebFlux manages its execution.
     *
     *
     * 7. REACTIVE DOES NOT NECESSARILY MEAN ASYNCHRONOUS
     *
     *    Moving Long.valueOf() inside map() does not make
     *    the conversion asynchronous or introduce a new thread.
     *
     *    The purpose is to bring the operation and its
     *    potential exceptions under Reactor's execution
     *    and error-handling mechanisms.
     *
     *
     * 8. IMPORTANT LIMITATION OF Mono.just()
     *
     *    Mono.just(request.pathVariable("id"))
     *
     *    The pathVariable() method itself is still evaluated
     *    eagerly, before Mono.just() is invoked.
     *
     *    Only the Long.valueOf() conversion inside map()
     *    is deferred until subscription.
     *
     *    If we also want exceptions from pathVariable()
     *    to participate in reactive error handling, use:
     *
     *    Mono.fromSupplier(() -> request.pathVariable("id"))
     *        .map(id -> Long.valueOf(id))
     *
     *    fromSupplier() defers the execution of the supplied
     *    function until subscription.
     *
     * ==========================================================
     */

    public Mono<ServerResponse> getAllAuthors(ServerRequest request) {

        return authorService.getAllAuthors()

                // Collects all emitted AuthorDTO objects into a List.
                // Flux<AuthorDTO> -> Mono<List<AuthorDTO>>
                .collectList()

                // ServerResponse.ok().bodyValue() returns Mono<ServerResponse>.
                //
                // Using map() would result in Mono<Mono<ServerResponse>>.
                //
                // flatMap() internally subscribes to the returned inner
                // publisher and flattens the result into Mono<ServerResponse>.
                //
                // Spring WebFlux manages the outer subscription.
                .flatMap(authorDTOS -> ServerResponse.ok().bodyValue(authorDTOS));
    }

    public Mono<ServerResponse> getAllAuthorsStream(ServerRequest request) {

        // Retrieves a Flux<AuthorDTO> from the service layer.
        //
        // delayElements() introduces a delay of one second between
        // individual author emissions without blocking the executing thread.
        Flux<AuthorDTO> authors = authorService.getAllAuthors()
                .delayElements(Duration.ofSeconds(1));

        // Constructs a single HTTP response with status 200 OK.
        return ServerResponse.ok()

                // Specifies Server-Sent Events (SSE) as the response content type.
                // This allows individual author emissions to be serialized
                // and flushed to the client without waiting for Flux completion.
                .contentType(MediaType.TEXT_EVENT_STREAM)

                // Unlike bodyValue(), body() can directly accept a reactive
                // publisher as the response body.
                //
                // Therefore, we do not need collectList() to accumulate
                // all AuthorDTO objects before constructing the response.
                //
                // We also do not need flatMap() because body() directly
                // returns the required Mono<ServerResponse>.
                //
                // This approach is preferable for streaming because:
                // 1. We avoid buffering all authors into a List.
                // 2. We do not need to wait for the Flux to complete.
                // 3. Individual authors can be delivered progressively.
                // 4. Spring WebFlux manages the subscription to the
                //    body publisher during HTTP response writing.
                //
                // Mono<ServerResponse> represents a single HTTP response,
                // whereas Flux<AuthorDTO> represents multiple data emissions
                // within the body of that same HTTP response.
                .body(authors, AuthorDTO.class);
    }

    @Transactional
    public Mono<ServerResponse> createAuthor(ServerRequest request) {
        return request
                .bodyToMono(AuthorDTO.class)
                // validate() is invoked inside flatMap().
                //
                // If validate() throws a ValidationException,
                // Reactor captures the exception and converts it
                // into a reactive onError signal.
                .flatMap(authorDTO -> validator.validate(authorDTO))
                .flatMap(authorService::createAuthor)
                .flatMap(authorDTO -> ServerResponse
                        .status(HttpStatus.CREATED)
                        .bodyValue(authorDTO));

    }

    @Transactional
    public Mono<ServerResponse> deleteAuthor(ServerRequest request) {

        // fromSupplier() defers the extraction and conversion of
        // the path variable until subscription.
        //
        // If Long.valueOf() throws a NumberFormatException,
        // Reactor converts it into a reactive onError signal,
        // allowing the router-level onError() to intercept it.
        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("id")))

                // The upstream publisher emits a Long value.
                //
                // deleteAuthorById() returns Mono<Void>, so flatMap()
                // is required to compose and subscribe to the inner
                // publisher representing the delete operation.
                //
                // Mono<Long> -> Mono<Void>
                .flatMap(id -> authorService.deleteAuthorById(id))

                // WHY then() INSTEAD OF flatMap()?
                //
                // The delete operation returns Mono<Void>, which does
                // not emit any value upon successful completion.
                // It only produces an onComplete or onError signal.
                //
                // Our previous approach:
                //
                // .flatMap(v -> ServerResponse.noContent().build());
                //
                // is incorrect because flatMap() requires an onNext
                // signal to execute its mapping function.
                //
                // Since Mono<Void> does not emit any value, the mapping
                // function would never execute, and consequently no
                // ServerResponse would be emitted.
                //
                // then(), on the other hand, does not depend on an
                // emitted value. It waits for the upstream publisher
                // to complete successfully before subscribing to the
                // next publisher.
                //
                // If deletion succeeds:
                //     onComplete -> Subscribe to response publisher
                //                -> HTTP 204 NO CONTENT
                //
                // If deletion fails:
                //     onError -> Skip the response publisher
                //             -> Propagate the exception downstream
                //             -> Router-level or global error handling
                //
                // Mono<Void> -> Mono<ServerResponse>
                .then(ServerResponse.noContent().build());
    }


    /*
     * ==========================================================
     * KEY LEARNINGS: flatMap() VS then()
     * ==========================================================
     *
     * 1. flatMap() IS VALUE-DEPENDENT
     *
     *    Simplified method signature:
     *
     *    <R> Mono<R> flatMap(Function<T, Mono<R>> mapper);
     *
     *    The mapping function executes only when the upstream
     *    publisher emits a value through an onNext signal.
     *
     *    If the publisher completes without emitting a value,
     *    the mapping function is skipped.
     *
     *
     * 2. then() IS COMPLETION-DEPENDENT
     *
     *    Simplified method signature:
     *
     *    <V> Mono<V> then(Mono<V> other);
     *
     *    then() ignores any upstream values and waits for
     *    successful completion of the upstream publisher.
     *
     *    After successful completion, it subscribes to the
     *    supplied publisher and propagates its result downstream.
     *
     *    It does not require an onNext signal.
     *
     *
     * 3. WHY Mono<Void> IS IMPORTANT HERE
     *
     *    Mono<Void> represents an operation that communicates
     *    completion or failure rather than an actual result.
     *
     *    Successful completion does not mean that null is emitted.
     *    No value is emitted at all.
     *
     *    Common use cases:
     *
     *        - Database deletion.
     *        - Completing a transaction.
     *        - Writing an HTTP response.
     *        - Other completion-oriented operations.
     *
     *
     * 4. WHY OUR ORIGINAL APPROACH WAS INCORRECT
     *
     *    .flatMap(id -> authorService.deleteAuthorById(id))
     *    .flatMap(v -> ServerResponse.noContent().build());
     *
     *    The first flatMap() produces Mono<Void>.
     *
     *    The second flatMap() waits for an emitted value,
     *    which Mono<Void> never produces.
     *
     *    Therefore, the second mapping function is skipped.
     *
     *
     * 5. WHY then() IS THE CORRECT CHOICE
     *
     *    We do not depend on a value returned by deletion.
     *    We only depend on its successful completion.
     *
     *    then() expresses this dependency explicitly.
     *
     *    Note that the response publisher is constructed during
     *    pipeline assembly, but then() subscribes to it only
     *    after successful completion of the delete operation.
     *
     *
     * 6. NON-BLOCKING EXECUTION
     *
     *    then() waits for successful completion reactively.
     *    It does not block the executing thread while waiting.
     *
     *    Spring WebFlux manages the overall subscription.
     *    No manual subscribe() or block() is required.
     *
     *
     * ==========================================================
     */

    public Mono<ServerResponse> getAuthorsByBookId(ServerRequest request, MediaType mediaType) {

        // Defers the extraction and conversion of the bookId
        // until subscription.
        //
        // Performing Long.valueOf() outside the reactive pipeline
        // could throw NumberFormatException before the handler
        // returns its publisher.
        //
        // fromSupplier() converts such exceptions into reactive
        // onError signals, allowing the router-level onError()
        // handler to intercept them.
        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("bookId")))

                // fromSupplier() returns Mono<Long>.
                //
                // Each branch of the switch expression returns
                // Mono<ServerResponse>.
                //
                // Therefore, flatMap() is required to compose the
                // returned publisher and avoid nested publishers.
                .flatMap(bookId -> {

                    // The MediaType is supplied by the Router rather than
                    // being hardcoded inside the Handler.
                    //
                    // This allows the same handler to support multiple
                    // response formats and processing strategies without
                    // duplicating request extraction or business logic.
                    //
                    // This demonstrates separation of concerns and
                    // handler reusability in the functional model.

                    return switch (mediaType) {

                        // NORMAL BATCH RESPONSE
                        //
                        // Collects all emitted AuthorDTO objects into a List.
                        // Flux<AuthorDTO> -> Mono<List<AuthorDTO>>
                        //
                        // collectList() waits for the Flux to complete
                        // without blocking the executing thread.
                        //
                        // flatMap() is required because bodyValue()
                        // returns another Mono<ServerResponse>.
                        //
                        // The ServerResponse is constructed only after
                        // all authors have been successfully retrieved.
                        //
                        // Database errors can therefore propagate to the
                        // router-level exception handler before the
                        // response is constructed.
                        case MediaType type when type.equals(MediaType.APPLICATION_JSON) ->
                                authorService.getAuthorByBookId(bookId)
                                        .collectList()
                                        .flatMap(authorDTOS -> ServerResponse.ok()
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .bodyValue(authorDTOS));

                        // STREAMING RESPONSE
                        //
                        // Passes the Flux directly as the HTTP response body.
                        //
                        // Unlike the batch response, we do not wait for
                        // the entire Flux to complete before constructing
                        // the ServerResponse.
                        //
                        // TEXT_EVENT_STREAM allows individual emissions
                        // to be serialized and flushed progressively.
                        //
                        // No additional collectList() or flatMap() is
                        // required because body() accepts a reactive
                        // publisher and returns Mono<ServerResponse>.
                        //
                        // Spring WebFlux manages the subscription to the
                        // body publisher during HTTP response writing.
                        //
                        // However, errors emitted during response writing
                        // may bypass router-level onError() and propagate
                        // towards the global WebExceptionHandler.
                        //
                        // If the response is already committed, even the
                        // global exception handler cannot replace it
                        // with a new HTTP error response.
                        case MediaType type when type.equals(MediaType.TEXT_EVENT_STREAM) -> ServerResponse.ok()
                                .contentType(MediaType.TEXT_EVENT_STREAM)
                                .body(authorService.getAuthorByBookId(bookId), AuthorDTO.class);

                        // Handles unsupported, non-null response media
                        // types by returning HTTP 406 NOT ACCEPTABLE.
                        default -> ServerResponse.status(HttpStatus.NOT_ACCEPTABLE)
                                .bodyValue("Unsupported response media type");
                    };
                });
    }

    /*
     * ==========================================================
     * KEY LEARNINGS: FUNCTIONAL MODEL AND HANDLER REUSABILITY
     * ==========================================================
     *
     * 1. GENERALIZATION OF HANDLER FUNCTIONS
     *
     *    Instead of creating separate handler methods for:
     *
     *        getAuthorsByBookIdBatch()
     *        getAuthorsByBookIdStream()
     *
     *    We create a single generalized handler:
     *
     *        getAuthorsByBookId(ServerRequest, MediaType)
     *
     *    The Router supplies the MediaType, which determines
     *    how the handler processes and constructs the response.
     *
     *    This avoids duplication of request extraction,
     *    service invocation and response-handling logic.
     *
     *
     * 2. SEPARATION OF CONCERNS
     *
     *    Each architectural layer has a distinct responsibility.
     *
     *    ROUTER:
     *
     *        Determines which handler should process the request
     *        and supplies route-specific configuration, such as
     *        the desired response MediaType.
     *
     *    HANDLER:
     *
     *        Extracts the incoming request parameters, invokes
     *        the service layer and constructs the HTTP response
     *        according to the supplied MediaType.
     *
     *    SERVICE:
     *
     *        Performs business logic and transforms Author
     *        entities into AuthorDTO objects.
     *
     *        The service returns Flux<AuthorDTO> without knowing
     *        whether the consumer requires a batch or stream.
     *
     *    REPOSITORY:
     *
     *        Executes the database query and exposes individual
     *        result rows through Flux<Author>.
     *
     *    Neither the service nor the repository needs to know
     *    about HTTP, ServerResponse, MediaType or routing.
     *
     *
     * 3. ADVANTAGE OF THE FUNCTIONAL MODEL
     *
     *    The functional model allows us to explicitly associate
     *    routes with parameterized handler functions.
     *
     *    For example:
     *
     *    builder.GET("/book/{bookId}", request ->
     *        authorHandler.getAuthorsByBookId(
     *            request, MediaType.APPLICATION_JSON));
     *
     *    builder.GET("/book/{bookId}/stream", request ->
     *        authorHandler.getAuthorsByBookId(
     *            request, MediaType.TEXT_EVENT_STREAM));
     *
     *    Both routes invoke the same handler method but supply
     *    different configurations.
     *
     *    This demonstrates:
     *
     *        a. Handler reusability.
     *        b. Programmatic route configuration.
     *        c. Separation of routing and request processing.
     *        d. Reduced code duplication.
     *        e. Flexible response construction.
     *
     *
     * 4. HANDLER FUNCTION CONTRACT
     *
     *    The HandlerFunction functional interface defines:
     *
     *        Mono<T> handle(ServerRequest request);
     *
     *    Our generalized handler accepts two arguments:
     *
     *        ServerRequest and MediaType.
     *
     *    Therefore, we cannot directly register it using a
     *    method reference as we would with a single-argument
     *    handler method.
     *
     *    Instead, we use a lambda expression:
     *
     *        request -> authorHandler.getAuthorsByBookId(
     *            request, MediaType.APPLICATION_JSON)
     *
     *    The lambda accepts only ServerRequest and returns
     *    Mono<ServerResponse>, satisfying the HandlerFunction
     *    contract.
     *
     *    The additional MediaType argument is supplied
     *    programmatically by the Router.
     *
     *
     * 5. PRESERVING REACTIVE FLEXIBILITY
     *
     *    Returning Flux<AuthorDTO> from the service layer
     *    preserves the ability to stream individual authors.
     *
     *    The decision to aggregate or stream the results is
     *    deferred until the Handler layer.
     *
     *    BATCH:
     *
     *        Flux<AuthorDTO>
     *              |
     *         collectList()
     *              |
     *        Mono<List<AuthorDTO>>
     *              |
     *           flatMap()
     *              |
     *        Mono<ServerResponse>
     *
     *    STREAM:
     *
     *        Flux<AuthorDTO>
     *              |
     *        body(Publisher, Class)
     *              |
     *        Mono<ServerResponse>
     *
     *    Both approaches execute a single SQL query per
     *    subscription and remain non-blocking.
     *
     *    The difference lies in how the database results
     *    are accumulated, processed and delivered.
     *
     *
     * 6. DIFFERENCE IN EXCEPTION-HANDLING BEHAVIOUR
     *
     *    BATCH RESPONSE:
     *
     *    Since collectList() consumes the Flux before the
     *    ServerResponse is constructed, database errors
     *    can propagate through the handler's returned Mono
     *    and be intercepted by router-level onError().
     *
     *
     *    STREAMING RESPONSE:
     *
     *    The ServerResponse is constructed with the Flux
     *    as its body.
     *
     *    Errors may occur later when Spring subscribes to
     *    the body publisher during response writing.
     *
     *    Such errors may bypass router-level onError()
     *    and propagate to the global WebExceptionHandler.
     *
     *    If the HTTP response is already committed, even
     *    the global exception handler cannot replace its
     *    status code or previously written content.
     *
     *
     * 7. COMPARISON WITH THE ANNOTATION-BASED MODEL
     *
     *    Similar functionality can also be achieved using
     *    annotation-based controllers and reusable methods.
     *
     *    However, the functional model makes the association
     *    between routes, handler functions and route-specific
     *    configurations explicit.
     *
     *    This is an architectural and programming advantage,
     *    not an inherent performance advantage.
     *
     *
     * 8. WHY USE A SWITCH STATEMENT?
     *
     *    If we only wanted to change the serialization format,
     *    the following implementation would be sufficient:
     *
     *    return ServerResponse.ok()
     *        .contentType(mediaType)
     *        .body(authorService.getAuthorByBookId(bookId),
     *              AuthorDTO.class);
     *
     *    However, the switch statement allows us to define
     *    different processing strategies, not just different
     *    response content types.
     *
     *    APPLICATION_JSON:
     *        Explicit aggregation before response construction.
     *
     *    TEXT_EVENT_STREAM:
     *        Progressive consumption during response writing.
     *
     *    This gives us greater control over buffering,
     *    streaming and exception-handling behaviour.
     *
     *
     * ==========================================================
     */

    /*
     * body() VS bodyValue()
     *
     * 1. bodyValue() accepts an actual Java object.
     *    It does not accept a reactive publisher.
     *
     * 2. body() accepts a reactive publisher whose values
     *    are consumed later during HTTP response writing.
     *
     * 3. When a service publisher is supplied directly to body(),
     *    errors emitted during its execution may occur outside
     *    the router-level exception handling boundary.
     *
     * 4. Using flatMap() to compose the service publisher
     *    ensures that the service operation succeeds before
     *    constructing the ServerResponse.
     *
     * 5. If the service operation fails, the error propagates
     *    through the handler pipeline and can be intercepted
     *    by the router's onError() mechanism.
     *
     * 6. Both approaches are non-blocking.
     *
     *    Waiting for a publisher to emit a value using flatMap()
     *    does not mean blocking the executing thread.
     */
    @Transactional
    public Mono<ServerResponse> linkBookToAuthor(ServerRequest request) {

        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("authorId")))
                .zipWith(Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("bookId"))))

                // Executes the service operation and propagates
                // the persisted AuthorBookDTO downstream.
                .flatMap(authorBookTuple -> authorService.linkBookToAuthor(
                        authorBookTuple.getT1(),
                        authorBookTuple.getT2()))

                // Constructs the HTTP response only after the
                // database operation completes successfully.
                .flatMap(authorBookDTO -> ServerResponse.ok()
                        .bodyValue(authorBookDTO));
    }

}