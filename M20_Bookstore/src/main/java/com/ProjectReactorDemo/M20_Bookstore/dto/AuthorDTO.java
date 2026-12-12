package com.ProjectReactorDemo.M20_Bookstore.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;

public record AuthorDTO(@Null(message = "ID NOT ALLOWED") Long id,
                        @NotBlank
                        @Size(min = 3, max = 20, message = "Author Name should be between 3 and 20 characters")
                        String authorName,
                        @NotBlank
                        @Size(min = 3, max = 20, message = "Description should be between 3 and 30 characters")
                        String authorDescription) {
}
