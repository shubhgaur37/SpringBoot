package com.ProjectReactorDemo.M20_AuthorService.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

@Table("author_books")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class AuthorBook {

    @Id
    @Embedded.Nullable
    AuthorBookId authorBookId;

}
