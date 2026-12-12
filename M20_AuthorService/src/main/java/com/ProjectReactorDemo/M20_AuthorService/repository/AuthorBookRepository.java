package com.ProjectReactorDemo.M20_AuthorService.repository;

import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBook;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBookId;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Mono;

public interface AuthorBookRepository
        extends ReactiveCrudRepository<AuthorBook, AuthorBookId> {

    // Explicit insert avoids ID-based update detection and handles duplicate links atomically.
    @Modifying
    @Query("""
            INSERT INTO author_books (author_id, book_id)
            VALUES (:authorId, :bookId)
            ON CONFLICT (author_id, book_id) DO NOTHING
            """)
    Mono<Void> linkBookToAuthor(Long authorId, Long bookId);
}
