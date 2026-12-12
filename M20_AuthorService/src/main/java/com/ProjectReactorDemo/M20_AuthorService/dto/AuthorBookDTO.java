package com.ProjectReactorDemo.M20_AuthorService.dto;


import com.ProjectReactorDemo.M20_AuthorService.entity.AuthorBook;
import jakarta.validation.constraints.NotNull;

public record AuthorBookDTO(
        @NotNull
        Long authorId,
        @NotNull
        Long bookId
) {

    public static AuthorBookDTO fromAuthorBook(AuthorBook authorBook) {
        return new AuthorBookDTO(authorBook.getAuthorBookId().getAuthorId(), authorBook.getAuthorBookId().getBookId());
    }
}

