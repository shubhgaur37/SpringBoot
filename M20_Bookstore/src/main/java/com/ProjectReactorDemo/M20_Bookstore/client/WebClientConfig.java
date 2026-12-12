package com.ProjectReactorDemo.M20_Bookstore.client;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

import static reactor.netty.http.HttpConnectionLiveness.log;

@Configuration
public class WebClientConfig {

    @Bean
    public WebClient authorWebClient() {

        return WebClient.builder()
                .baseUrl("http://localhost:9090/authors")
                .defaultHeader(HttpHeaders.CONTENT_TYPE,
                        MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT,
                        MediaType.APPLICATION_JSON_VALUE)
                .defaultStatusHandler(HttpStatusCode::is5xxServerError,
                        response -> {

                            log.error("AuthorService returned HTTP status: {}",
                                    response.statusCode());

                            return response.createException();
                        })
                .build();
    }
}
