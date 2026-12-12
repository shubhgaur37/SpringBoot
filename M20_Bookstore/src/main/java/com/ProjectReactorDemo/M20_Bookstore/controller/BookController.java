package com.ProjectReactorDemo.M20_Bookstore.controller;

import com.ProjectReactorDemo.M20_Bookstore.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_Bookstore.dto.BookDTO;
import com.ProjectReactorDemo.M20_Bookstore.service.BookService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@RestController
@RequestMapping("/books")
public class BookController {
    BookService bookService;

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<BookDTO> getAllBooksStream(@RequestParam(value = "author", required = false) String author) {
        return bookService.getAllBooks(author).delayElements(Duration.ofMillis(1000));
    }

    @GetMapping
    Mono<ResponseEntity<List<BookDTO>>> getAllBooksBatch(@RequestParam(value = "author", required = false) String author) {
        return bookService.getAllBooks(author)
                .collectList().map(ResponseEntity::ok);
    }

    // IMP:
    // @GetMapping(params = {"min", "max"})
    // Tells Spring which controller method to invoke.

    // @RequestParam Long min
    // Tells Spring how to populate the method argument.
    @GetMapping(params = {"min" , "max"})
    Mono<ResponseEntity<List<BookDTO>>> getAllBooksBetweenPrice(@RequestParam(value = "min") Long min, @RequestParam(value = "max") Long max) {
        return bookService.getAllBooksBetweenPriceRange(min, max).collectList().map(ResponseEntity::ok);
    }

    @GetMapping("/{bookId}")
    Mono<ResponseEntity<BookDTO>> getBookByID(@PathVariable Long bookId) {
        return bookService.getBookById(bookId).map(ResponseEntity::ok);
    }

    @PostMapping
    Mono<ResponseEntity<BookDTO>> createBook(@RequestBody @Valid BookDTO bookRequest) {
        return bookService.createBook(bookRequest)
                .map((bookDTO -> ResponseEntity.
                        status(HttpStatus.CREATED)
                        .body(bookDTO))
                );
    }

    @GetMapping("/{bookId}/authors")
    public Mono<ResponseEntity<List<AuthorDTO>>> findAuthorsByBookId(@PathVariable("bookId") Long bookId){
        return bookService.getAuthorsByBookID(bookId)
                .collectList()
                .map(ResponseEntity::ok);
    }
}
