package com.ProjectReactorDemo.M20_Bookstore.client;

import io.netty.channel.ChannelOption;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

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

                // Centralized handling of HTTP 5xx responses
                // returned by AuthorService.
                .defaultStatusHandler(HttpStatusCode::is5xxServerError,
                        response -> {

                            log.error("AuthorService returned HTTP status: {}",
                                    response.statusCode());

                            // Creates a WebClientResponseException containing
                            // the HTTP status, response headers and response body.
                            //
                            // WebClient propagates this exception downstream
                            // as a reactive onError signal.
                            return response.createException();
                        })

                .build();
    }
}
