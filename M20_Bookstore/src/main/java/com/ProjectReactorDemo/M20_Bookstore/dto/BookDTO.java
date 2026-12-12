package com.ProjectReactorDemo.M20_Bookstore.dto;

import com.ProjectReactorDemo.M20_Bookstore.entity.Book;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDateTime;

@NoArgsConstructor
@AllArgsConstructor
@Setter
@Getter
@Builder
public class BookDTO {
    @Null(message = "Id cannot be set by user")
    Long id;
    @NotBlank
    @Size(min = 3, max = 20, message = "Size should be between 3 and 20 characters")
    String title;
    @NotBlank
    String author;

    @NotNull(message = "Price cannot be null")
    @DecimalMin(value = "1", message = "Price must be at least 1.0")
    @DecimalMax(value = "2000.0", message = "Price must not exceed 2000.0")
    Double price;

    LocalDateTime createdAt;
    LocalDateTime updatedAt;

    public static BookDTO fromBook(Book book) {
        return BookDTO.builder()
                .id(book.getId())
                .title(book.getTitle())
                .author(book.getAuthor())
                .price(book.getPrice())
                .createdAt(book.getCreatedAt())
                .updatedAt(book.getUpdatedAt())
                .build();
    }
}
