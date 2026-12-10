package com.ProjectReactorDemo.M20_AuthorService.entity;

import com.ProjectReactorDemo.M20_AuthorService.dto.AuthorDTO;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("authors")
@Getter
@Setter
@AllArgsConstructor
public class Author {
    @Id
    Long id;
    String authorName;
    String authorDescription;

    public static Author fromAuthorDTO(AuthorDTO author) {
        return new Author(author.id(), author.authorName(), author.authorDescription());
    }
}
