package com.ProjectReactorDemo.M20_AuthorService.service;

import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorBookDTO;
import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_AuthorService.entity.Author;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBook;
import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBookId;
import com.ProjectReactorDemo.M20_AuthorService.error.ResourceNotFoundException;
import com.ProjectReactorDemo.M20_AuthorService.repository.AuthorBookRepository;
import com.ProjectReactorDemo.M20_AuthorService.repository.AuthorRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorService {

    AuthorRepository authorRepository;
    AuthorBookRepository authorBookRepository;

    public Mono<AuthorDTO> getAuthorById(Long id) {

        return authorRepository.findById(id)

                // findById() returns Mono<Author>.
                //
                // If no author is found, the publisher completes empty.
                // switchIfEmpty() internally subscribes to Mono.error(),
                // which propagates an onError signal downstream.
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Author",id.toString())))
                // Performs a synchronous entity-to-DTO transformation.
                // Since fromAuthor() returns AuthorDTO and not another
                // publisher, map() is sufficient.
                .map(AuthorDTO::fromAuthor);
    }

    public Flux<AuthorDTO> getAllAuthors() {
        return authorRepository.findAll()
                .map(author -> AuthorDTO.fromAuthor(author));
    }

    public Mono<AuthorDTO> createAuthor(AuthorDTO authorDTO) {

        // Retrieves an existing author using the author name.
        //
        // The author_name column has a UNIQUE constraint, ensuring
        // that multiple authors with the same name cannot exist.
        return authorRepository.findByAuthorName(authorDTO.authorName())

                // If the author already exists, the existing Author
                // entity is propagated downstream without modification.
                //
                // If no author exists, the upstream publisher completes
                // without emitting a value.
                //
                // switchIfEmpty() subscribes to the fallback publisher
                // only when the upstream publisher completes empty.
                //
                // Without Mono.defer(), Java would immediately evaluate:
                //
                // 1. Author.fromAuthorDTO(authorDTO)
                // 2. authorRepository.save(...)
                //
                // Although the actual database INSERT would still be lazy,
                // the entity and fallback publisher would be constructed
                // unnecessarily during pipeline construction.
                //
                // Mono.defer() delays both entity construction and the
                // invocation of save() until the fallback is required.
                .switchIfEmpty(Mono.defer(() ->
                        authorRepository.save(Author.fromAuthorDTO(authorDTO))))

                // Converts either the existing or newly created author
                // into an AuthorDTO.
                //
                // Both scenarios return the author ID required by
                // BookService to establish the author-book relationship.
                .map(author -> AuthorDTO.fromAuthor(author));
    }

    public Mono<Void> deleteAuthorById(Long id) {
        return authorRepository.deleteById(id);
    }

    public Flux<AuthorDTO> getAuthorByBookId(Long bookId) {
        return authorRepository
                .findAuthorsByBookId(bookId)
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Author with bookId", bookId.toString())))
                .map(author -> AuthorDTO.fromAuthor(author));
    }

    public Mono<AuthorBookDTO> linkBookToAuthor(Long authorId, Long bookId) {

        // Constructs the composite primary key representing
        // the author-book relationship.
        AuthorBookId authorBookId = new AuthorBookId(authorId, bookId);

        // Inserts the mapping if it does not already exist.
        //
        // If the mapping exists, PostgreSQL performs no operation
        // and the publisher completes successfully, throwing no error.
        return authorBookRepository.linkBookToAuthor(authorId, bookId)

                // Returns the corresponding DTO only after the
                // database operation completes successfully.
                //
                // Since the mapping contains only the two IDs,
                // there is no need to retrieve the entity again.
                //
                // If the database operation fails, thenReturn()
                // does not emit the DTO and the error propagates.
                .thenReturn(AuthorBookDTO.fromAuthorBook(
                        new AuthorBook(authorBookId)));
    }

    /*
     * Mono<Void> does not mean that an operation cannot fail.
     *
     * It means that the publisher does not emit an onNext value.
     *
     * It can still produce two terminal signals:
     *
     *     onComplete()      -> Successful completion.
     *     onError(Throwable) -> Failed execution.
     *
     * @Modifying does not suppress database exceptions.
     *
     * ON CONFLICT DO NOTHING handles only the specified
     * uniqueness conflict, not other database failures.
     *
     * thenReturn() emits the supplied value only after
     * successful upstream completion.
     */
}