package com.ProjectReactorDemo.M20_Bookstore.service;


import com.ProjectReactorDemo.M20_Bookstore.dto.BookDTO;
import com.ProjectReactorDemo.M20_Bookstore.entity.Book;
import com.ProjectReactorDemo.M20_Bookstore.repository.BookRepository;
import com.ProjectReactorDemo.M20_Bookstore.error.ResourceNotFoundException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@RequiredArgsConstructor
@Slf4j
public class BookService {
    BookRepository bookRepository;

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

    public Mono<BookDTO> createBook(BookDTO bookRequest) {

        return bookRepository
                .existsByTitle(bookRequest.getTitle())

                // flatMap() is used when the operation returns another Publisher.
                // Common use cases include reactive database operations,
                // external API calls and asynchronous operations.
                //
                // It internally subscribes to the inner publisher and
                // forwards its emitted value downstream.
                //
                // If we use map() here, the resulting publisher would be
                // Mono<Mono<Book>> instead of Mono<Book>.
                //
                // The inner Mono would be treated as a normal Java object.
                // Since it is not subscribed to, the INSERT query would
                // not be executed, even though the SELECT query executes.
                //
                // Similarly, returning Mono.error() inside map() would not
                // propagate the inner publisher's error unless subscribed to.
                //
                // flatMap() handles inner subscriptions, error propagation
                // and completion within a single reactive pipeline.
                .flatMap((exists) -> {

                    if (exists)
                        return Mono.error(new IllegalArgumentException(
                                "Book with title:" + bookRequest.getTitle() + " already exists!"));

                    return bookRepository.save(Book.fromBookDTO(bookRequest));
                })

                // map() is used for synchronous value transformations,
                // such as DTO conversions, calculations and string manipulation.
                //
                // Since fromBook() directly returns a BookDTO and not
                // a Publisher, no additional subscription is required.
                //
                // Transforms Mono<Book> into Mono<BookDTO>.
                .map(BookDTO::fromBook)
                .doOnSuccess((bookDTO -> log.info("Created Book with id: {}", bookDTO.getId())));
    }

    public Flux<BookDTO> getAllBooksBetweenPriceRange(Long min, Long max) {
        return bookRepository.findBooksInPriceRange(min,max).map(BookDTO::fromBook);
    }
}
