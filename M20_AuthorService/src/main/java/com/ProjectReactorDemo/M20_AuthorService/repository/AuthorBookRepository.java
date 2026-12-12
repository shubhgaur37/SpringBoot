package com.ProjectReactorDemo.M20_AuthorService.repository;

import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBook;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBookId;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Mono;

public interface AuthorBookRepository
        extends ReactiveCrudRepository<AuthorBook, AuthorBookId> {

    // @Modifying instructs Spring Data R2DBC to execute
    // this query as a database modification operation
    // rather than a query that retrieves and maps rows.
    //
    // Mono<Void> discards the affected row count and
    // propagates only successful completion or failure.
    //
    // ON CONFLICT DO NOTHING ensures that an existing
    // author-book mapping is treated as a successful operation.
    @Modifying
    @Query("""
        INSERT INTO author_books (author_id, book_id)
        VALUES (:authorId, :bookId)
        ON CONFLICT (author_id, book_id) DO NOTHING
        """)
    Mono<Void> linkBookToAuthor(Long authorId, Long bookId);
}