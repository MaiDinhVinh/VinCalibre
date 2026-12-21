package com.vincalibre.vincalibre.dto.copy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BookCopyRequest(
        @NotNull(message = "Book ID is required")
        Integer bookId,

        @NotBlank(message = "Inventory code is required")
        @Size(max = 30, message = "Inventory code must not exceed 30 characters")
        String inventoryCode,

        @Size(max = 50, message = "Shelf location must not exceed 50 characters")
        String shelfLocation
) {
}
