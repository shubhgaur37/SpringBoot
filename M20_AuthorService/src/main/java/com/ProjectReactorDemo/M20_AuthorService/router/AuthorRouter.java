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
                .path("/authors", (builder) -> {
                    builder.GET("", authorHandler::getAllAuthors);

                    builder.GET("/{id}", authorHandler::getAuthorById);

                    builder.POST("", authorHandler::createAuthor);

                    builder.onError(ValidationException.class, (error, request) -> {

                        ApiError apiError = new ApiError(
                                error.getMessage(), HttpStatus.BAD_REQUEST);

                        return ServerResponse.badRequest().bodyValue(apiError);
                    });

                    builder.DELETE("/{id}", authorHandler::deleteAuthor)
                            .onError(NumberFormatException.class,
                                    (error, request) -> {

                                        return ServerResponse.badRequest()
                                                .bodyValue(new ApiError("Only Integer Id's are allowed", HttpStatus.BAD_REQUEST));
                                    });

                    builder.GET("/books/{bookId}", (request ->
                            authorHandler.getAuthorsByBookId(request, MediaType.APPLICATION_JSON)));

                    builder.GET("/books/{bookId}/stream", (request ->
                            authorHandler.getAuthorsByBookId(request, MediaType.TEXT_EVENT_STREAM)));

                    builder.POST("/{authorId}/books/{bookId}",
                            authorHandler::linkBookToAuthor);
                })
                .build();
        return routes;
    }

}
