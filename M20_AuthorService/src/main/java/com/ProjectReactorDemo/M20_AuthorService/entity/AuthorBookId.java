package com.ProjectReactorDemo.M20_AuthorService.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class AuthorBookId {
    Long authorId;
    Long bookId;
}
