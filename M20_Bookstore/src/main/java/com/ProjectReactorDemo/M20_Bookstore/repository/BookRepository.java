package com.ProjectReactorDemo.M20_Bookstore.repository;

import com.ProjectReactorDemo.M20_Bookstore.entity.Book;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public interface BookRepository extends ReactiveCrudRepository<Book, Long> {

    public Mono<Boolean> existsByTitle(String name);

    @Query("SELECT * FROM \"Books\" WHERE author = $1")
    Flux<Book> findAllByAuthor(String author);

    @Query("SELECT * FROM \"Books\" WHERE price BETWEEN $1 AND $2")
    Flux<Book> findBooksInPriceRange(Long min, Long max);

}
