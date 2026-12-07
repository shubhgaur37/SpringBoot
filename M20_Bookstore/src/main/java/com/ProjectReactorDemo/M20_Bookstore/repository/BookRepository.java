package com.ProjectReactorDemo.M20_Bookstore.repository;

import com.ProjectReactorDemo.M20_Bookstore.entity.Book;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public interface BookRepository extends ReactiveCrudRepository<Book,Long> {


    public Mono<Boolean> existsByTitle(String name);

    /**
     * Finds all books by an exact author match.
     *
     * Note: While Spring Data R2DBC automatically generates SQL for derived method names
     * (like findAllByAuthor), adding @Query overrides that behavior with standard native SQL
     * (not JPQL), requiring actual database table and column names.
     * Double quotes around "Books" preserve the uppercase table name in PostgreSQL.
     */
    @Query("SELECT * FROM \"Books\" WHERE author = $1") // Native PostgreSQL query; $1 binds the first method parameter safely
    Flux<Book> findAllByAuthor(String author);

    @Query("SELECT * FROM \"Books\" WHERE price BETWEEN $1 AND $2")
    Flux<Book> findBooksInPriceRange(Long min, Long max);

}