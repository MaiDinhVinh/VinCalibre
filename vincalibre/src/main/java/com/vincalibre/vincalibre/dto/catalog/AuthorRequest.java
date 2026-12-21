package com.vincalibre.vincalibre.dto.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AuthorRequest(
        @NotBlank(message = "Author name is required")
        @Size(max = 150, message = "Author name must not exceed 150 characters")
        String authorName
) {
}
