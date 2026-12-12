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
        return (author == null || author.isBlank() ? bookRepository.findAll(): bookRepository.findAllByAuthor(author))
                .map(BookDTO::fromBook);

    }
    public Mono<BookDTO> getBookById(Long id) {

        return bookRepository.findById(id)

                // findById() returns a Mono<Book>.
                //
                // If the book exists, the publisher emits the Book entity.
                // Otherwise, it completes without emitting any value (Mono.empty()).
                //
                // switchIfEmpty() internally subscribes to the alternative
                // publisher when the upstream publisher completes empty.
                //
                // Therefore, we do not need flatMap() or an explicit subscribe()
                // to execute the alternative Mono.error() publisher.
                //
                // Upon subscription, Mono.error() emits an onError signal
                // containing the ResourceNotFoundException.
                //
                // The error propagates downstream, skipping subsequent
                // value transformation operators such as map().
                //
                // Spring WebFlux receives this error signal and invokes
                // the matching @ExceptionHandler in GlobalExceptionHandler.
                .switchIfEmpty(Mono.error(
                        new ResourceNotFoundException("Book", id.toString())))

                // Transforms the Book entity into a BookDTO.
                // Executed only when the upstream publisher emits a Book.
                // This operation is skipped if an error signal is received.
                .map(BookDTO::fromBook);
    }

    @Transactional
    public Mono<BookDTO> createBook(BookDTO bookRequest) {

        return bookRepository
                .existsByTitle(bookRequest.getTitle())

                // Checks whether a book with the same title already exists.
                //
                // flatMap() is used because both Mono.error() and
                // authorService.createAuthor() return reactive publishers.
                .flatMap(exists -> {

                    if (exists)
                        return Mono.error(new IllegalArgumentException(
                                "Book with title:" + bookRequest.getTitle()
                                        + " already exists!"));

                    // Creates the author if absent or retrieves the
                    // existing author if already present.
                    //
                    // Both cases return an AuthorDTO containing
                    // the corresponding author ID.
                    return authorService.createAuthor(
                            new AuthorDTO(null,
                                    bookRequest.getAuthor(),
                                    "CREATED BY BOOK SERVICE"));
                })

                // At this point, the author ID is available.
                .flatMap(authorDTO -> {

                    // Persists the book in the local database.
                    return bookRepository.save(Book.fromBookDTO(bookRequest))

                            // At this point, both the author ID and
                            // the database-generated book ID are available.
                            //
                            // The inner lambda can access authorDTO from
                            // the enclosing flatMap() lambda.
                            .flatMap(book -> {

                                // Establishes the relationship between
                                // the author and the newly created book.
                                //
                                // linkBookToAuthor() returns Mono<Void>
                                // because we only need confirmation that
                                // the operation completed successfully.
                                return authorService.linkBookToAuthor(
                                                authorDTO.id(),
                                                book.getId())

                                        // Mono<Void> does not emit a value.
                                        //
                                        // thenReturn() waits for successful
                                        // completion of the mapping operation
                                        // before emitting the persisted Book.
                                        //
                                        // If the mapping operation fails,
                                        // the error propagates downstream
                                        // instead of emitting the Book.
                                        .thenReturn(book);
                            });
                })

                // Converts the persisted Book into BookDTO only after
                // all three operations have completed successfully.
                //
                // map() is sufficient because fromBook() returns
                // a regular Java object rather than a Publisher.
                .map(BookDTO::fromBook)

                // Logs successful completion of the business pipeline.
                .doOnSuccess(bookDTO ->
                        log.info("Created Book with id: {}", bookDTO.getId()));
    }

    public Flux<AuthorDTO> getAuthorsByBookID(Long bookId){
        return authorService.getAuthorsFromBook(bookId);
    }

    public Flux<BookDTO> getAllBooksBetweenPriceRange(Long min, Long max) {
        return bookRepository.findBooksInPriceRange(min,max).map(BookDTO::fromBook);
    }
}
