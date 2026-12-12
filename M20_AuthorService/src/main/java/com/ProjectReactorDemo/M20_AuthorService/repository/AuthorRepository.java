package com.ProjectReactorDemo.M20_AuthorService.repository;

import com.ProjectReactorDemo.M20_AuthorService.entity.Author;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface AuthorRepository extends ReactiveCrudRepository<Author, Long> {
    Mono<Boolean> existsByAuthorName(String name);

    @Query("""
            SELECT authors.*
            FROM authors
            INNER JOIN author_books
                ON authors.id = author_books.author_id
            WHERE author_books.book_id = $1
            """)
    Flux<Author> findAuthorsByBookId(Long bookId);

    Mono<Author> findByAuthorName(String authorName);
}
