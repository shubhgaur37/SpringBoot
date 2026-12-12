package com.ProjectReactorDemo.M20_Bookstore.entity;

import com.ProjectReactorDemo.M20_Bookstore.dto.BookDTO;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Table("Books")
@Getter
@Builder
public class Book {

    @Id
    Long id;

    String title;
    String author;
    Double price;

    @CreatedDate
    LocalDateTime createdAt;

    @LastModifiedDate
    LocalDateTime updatedAt;

    public static Book fromBookDTO(BookDTO bookDTO) {
        return Book.builder()
                .title(bookDTO.getTitle())
                .author(bookDTO.getAuthor())
                .price(bookDTO.getPrice())
                .build();
    }

}
