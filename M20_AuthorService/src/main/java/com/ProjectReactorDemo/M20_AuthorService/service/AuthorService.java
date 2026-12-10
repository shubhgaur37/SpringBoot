package com.ProjectReactorDemo.M20_AuthorService.service;

import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorDTO;
import com.ProjectReactorDemo.M20_AuthorService.entity.Author;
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

    public Mono<AuthorDTO> getAuthorById(Long id) {

        return authorRepository.findById(id)

                // findById() returns Mono<Author>.
                //
                // If no author is found, the publisher completes empty.
                // switchIfEmpty() internally subscribes to Mono.error(),
                // which propagates an onError signal downstream.
                .switchIfEmpty(Mono.error(
                        new RuntimeException("Author Not Found with id:" + id)))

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
        return authorRepository
                .existsByAuthorName(authorDTO.authorName())
                .flatMap((exists) -> {
                    if (exists)
                        return Mono.error(new RuntimeException("Author already exists with name: " + authorDTO.authorName()));

                    return authorRepository.save(Author.fromAuthorDTO(authorDTO));
                })
                // this returns Mono<Processed Input> : if some expression returning mono or flux is used,
                // then flatmap is the preferred choice as it ensures to flatten those publishers and subscribes to it.
                .map(author -> AuthorDTO.fromAuthor(author))
                .doOnSuccess((temp) -> log.info("Created author with id: " + authorDTO.id()));

    }

    public Mono<Void> deleteAuthorById(Long id) {
        return authorRepository.deleteById(id);
    }

    public Flux<AuthorDTO> getAuthorByBookId(Long bookId) {
        return authorRepository
                .findAuthorsByBookId(bookId)
                .map(author -> AuthorDTO.fromAuthor(author));
    }
}