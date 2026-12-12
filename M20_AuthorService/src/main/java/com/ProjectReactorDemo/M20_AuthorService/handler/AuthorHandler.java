package com.ProjectReactorDemo.M20_AuthorService.handler;

import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_AuthorService.service.AuthorService;
import com.ProjectReactorDemo.M20_AuthorService.validator.RequestValidator;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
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

    RequestValidator validator;

    public Mono<ServerResponse> getAuthorById(ServerRequest request) {

        return Mono.just(request.pathVariable("id"))
                .map(id -> Long.valueOf(id))
                .flatMap(id -> authorService.getAuthorById(id))
                .flatMap((authorDTO) -> ServerResponse.ok()
                        .bodyValue(authorDTO));
    }

    public Mono<ServerResponse> getAllAuthors(ServerRequest request) {

        return authorService.getAllAuthors()
                .collectList()
                .flatMap(authorDTOS -> ServerResponse.ok().bodyValue(authorDTOS));
    }

    public Mono<ServerResponse> getAllAuthorsStream(ServerRequest request) {

        Flux<AuthorDTO> authors = authorService.getAllAuthors()
                .delayElements(Duration.ofSeconds(1));

        return ServerResponse.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(authors, AuthorDTO.class);
    }

    @Transactional
    public Mono<ServerResponse> createAuthor(ServerRequest request) {
        return request
                .bodyToMono(AuthorDTO.class)
                .flatMap(authorDTO -> validator.validate(authorDTO))
                .flatMap(authorService::createAuthor)
                .flatMap(authorDTO -> ServerResponse
                        .status(HttpStatus.CREATED)
                        .bodyValue(authorDTO));

    }

    @Transactional
    public Mono<ServerResponse> deleteAuthor(ServerRequest request) {

        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("id")))
                .flatMap(id -> authorService.deleteAuthorById(id))
                .then(ServerResponse.noContent().build());
    }

    public Mono<ServerResponse> getAuthorsByBookId(ServerRequest request, MediaType mediaType) {

        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("bookId")))
                .flatMap(bookId -> {

                    return switch (mediaType) {

                        case MediaType type when type.equals(MediaType.APPLICATION_JSON) ->
                                authorService.getAuthorByBookId(bookId)
                                        .collectList()
                                        .flatMap(authorDTOS -> ServerResponse.ok()
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .bodyValue(authorDTOS));

                        case MediaType type when type.equals(MediaType.TEXT_EVENT_STREAM) -> ServerResponse.ok()
                                .contentType(MediaType.TEXT_EVENT_STREAM)
                                .body(authorService.getAuthorByBookId(bookId), AuthorDTO.class);

                        default -> ServerResponse.status(HttpStatus.NOT_ACCEPTABLE)
                                .bodyValue("Unsupported response media type");
                    };
                });
    }

    @Transactional
    public Mono<ServerResponse> linkBookToAuthor(ServerRequest request) {

        return Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("authorId")))
                .zipWith(Mono.fromSupplier(() -> Long.valueOf(request.pathVariable("bookId"))))
                .flatMap(authorBookTuple -> authorService.linkBookToAuthor(
                        authorBookTuple.getT1(),
                        authorBookTuple.getT2()))
                .flatMap(authorBookDTO -> ServerResponse.ok()
                        .bodyValue(authorBookDTO));
    }

}
