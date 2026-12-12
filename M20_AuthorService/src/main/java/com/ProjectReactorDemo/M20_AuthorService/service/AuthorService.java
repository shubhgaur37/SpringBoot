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
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Author", id.toString())))
                .map(AuthorDTO::fromAuthor);
    }

    public Flux<AuthorDTO> getAllAuthors() {
        return authorRepository.findAll()
                .map(author -> AuthorDTO.fromAuthor(author));
    }

    public Mono<AuthorDTO> createAuthor(AuthorDTO authorDTO) {

        // Construct the save publisher only if the author lookup completes empty.
        return authorRepository.findByAuthorName(authorDTO.authorName())
                .switchIfEmpty(Mono.defer(() ->
                        authorRepository.save(Author.fromAuthorDTO(authorDTO))))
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

        AuthorBookId authorBookId = new AuthorBookId(authorId, bookId);

        return authorBookRepository.linkBookToAuthor(authorId, bookId)
                .thenReturn(AuthorBookDTO.fromAuthorBook(
                        new AuthorBook(authorBookId)));
    }

}
