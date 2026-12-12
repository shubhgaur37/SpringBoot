package com.ProjectReactorDemo.M20_Bookstore.service;

import com.ProjectReactorDemo.M20_Bookstore.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_Bookstore.dto.BookDTO;
import com.ProjectReactorDemo.M20_Bookstore.entity.Book;
import com.ProjectReactorDemo.M20_Bookstore.repository.BookRepository;
import com.ProjectReactorDemo.M20_Bookstore.error.ResourceNotFoundException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@RequiredArgsConstructor
@Slf4j
public class BookService {
    BookRepository bookRepository;
    AuthorService authorService;

    public Flux<BookDTO> getAllBooks(String author) {
        return (author == null || author.isBlank() ? bookRepository.findAll() : bookRepository.findAllByAuthor(author))
                .map(BookDTO::fromBook);

    }
    public Mono<BookDTO> getBookById(Long id) {

        return bookRepository.findById(id)
                .switchIfEmpty(Mono.error(
                        new ResourceNotFoundException("Book", id.toString())))
                .map(BookDTO::fromBook);
    }

    // This transaction covers BookstoreDB only, not AuthorService writes.
    @Transactional
    public Mono<BookDTO> createBook(BookDTO bookRequest) {

        return bookRepository
                .existsByTitle(bookRequest.getTitle())
                .flatMap(exists -> {

                    if (exists)
                        return Mono.error(new IllegalArgumentException(
                                "Book with title:" + bookRequest.getTitle()
                                        + " already exists!"));

                    return authorService.createAuthor(
                            new AuthorDTO(null,
                                    bookRequest.getAuthor(),
                                    "CREATED BY BOOK SERVICE"));
                })
                .flatMap(authorDTO -> {

                    return bookRepository.save(Book.fromBookDTO(bookRequest))
                            .flatMap(book -> {

                                return authorService.linkBookToAuthor(
                                                authorDTO.id(),
                                                book.getId())
                                        .thenReturn(book);
                            });
                })
                .map(BookDTO::fromBook)
                .doOnSuccess(bookDTO ->
                        log.info("Created Book with id: {}", bookDTO.getId()));
    }

    public Flux<AuthorDTO> getAuthorsByBookID(Long bookId) {
        return authorService.getAuthorsFromBook(bookId);
    }

    public Flux<BookDTO> getAllBooksBetweenPriceRange(Long min, Long max) {
        return bookRepository.findBooksInPriceRange(min, max).map(BookDTO::fromBook);
    }
}
