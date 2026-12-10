package com.ProjectReactorDemo.M20_AuthorService.dto;

import com.ProjectReactorDemo.M20_AuthorService.entity.Author;

public record AuthorDTO(Long id, String authorName, String authorDescription) {

    public static AuthorDTO fromAuthor(Author author) {
        return new AuthorDTO(author.getId(), author.getAuthorName(), author.getAuthorDescription());
    }
}
