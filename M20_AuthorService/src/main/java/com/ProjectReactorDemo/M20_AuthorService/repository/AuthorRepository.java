package com.ProjectReactorDemo.M20_AuthorService.repository;

import com.ProjectReactorDemo.M20_AuthorService.entity.Author;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;


public interface AuthorRepository extends ReactiveCrudRepository<Author, Long> {
    Mono<Boolean> existsByAuthorName(String name);

    /*
     * Retrieves all authors associated with a particular book ID
     * using the author_books junction table.
     *
     * SQL QUERY:
     *
     * INNER JOIN combines the authors and author_books tables
     * based on the author_id column.
     *
     * The WHERE clause filters the records associated with
     * the given bookId.
     *
     * Since the composite primary key (author_id, book_id)
     * prevents duplicate associations, DISTINCT is not required.
     *
     *
     * WHY FLUX INSTEAD OF MONO<List<Author>>?
     *
     * 1. A single SQL query is executed per subscription,
     *    irrespective of the number of authors returned.
     *
     *    Flux does not imply that a separate database query
     *    is executed for every emitted author.
     *
     * 2. Spring Data R2DBC maps individual SQL result rows
     *    into Author entities and emits them through a Flux.
     *
     *    It does not automatically aggregate multiple result
     *    rows into Mono<List<Author>>.
     *
     * 3. Flux preserves the ability to stream data and process
     *    individual records as they become available, without
     *    waiting for the entire result set to be consumed.
     *
     * 4. Flux supports element-level backpressure, allowing
     *    downstream consumers to control their demand.
     *
     * 5. Returning Flux from the repository gives the service
     *    layer the flexibility to decide whether to:
     *
     *      a. Process individual authors progressively.
     *      b. Stream authors directly to the client.
     *      c. Aggregate all authors using collectList().
     *
     * 6. Both Flux<Author> and Mono<List<Author>> can be
     *    non-blocking.
     *
     *    collectList() waits for the upstream Flux to complete
     *    without blocking the executing thread, but requires
     *    all emitted elements to be accumulated in memory.
     *
     * 7. Since a book generally has a small number of authors,
     *    collecting the results into Mono<List<AuthorDTO>>
     *    at the service layer is a reasonable approach.
     *
     *
     * QUERY OPTIMISATION:
     *
     * The existing composite primary key (author_id, book_id)
     * is efficient for retrieving books associated with an author.
     *
     * However, this query filters using book_id.
     *
     * A reverse composite index (book_id, author_id) can
     * improve the efficiency of retrieving authors associated
     * with a particular book.
     *
     * CREATE INDEX IF NOT EXISTS idx_author_books_book_author
     *     ON author_books (book_id, author_id);
     *
     * PostgreSQL's query planner determines whether using
     * this index is beneficial during query execution.
     */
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
