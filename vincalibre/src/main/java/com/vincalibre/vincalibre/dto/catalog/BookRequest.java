package com.vincalibre.vincalibre.dto.catalog;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BookRequest(
        @Pattern(
                regexp = "^[0-9][0-9-]{8,15}[0-9Xx]$",
                message = "ISBN must be a valid ISBN-10 or ISBN-13 with optional hyphens"
        )
        @Size(max = 17, message = "ISBN must not exceed 17 characters")
        String isbn,

        @NotBlank(message = "Title is required")
        @Size(max = 255, message = "Title must not exceed 255 characters")
        String title,

        @Min(value = 1000, message = "Publication year must be between 1000 and 2100")
        @Max(value = 2100, message = "Publication year must be between 1000 and 2100")
        Short publicationYear,

        @NotNull(message = "Category ID is required")
        Integer categoryId,

        Boolean active,

        @NotEmpty(message = "At least one author is required")
        List<@NotNull Integer> authorIds
) {
}
