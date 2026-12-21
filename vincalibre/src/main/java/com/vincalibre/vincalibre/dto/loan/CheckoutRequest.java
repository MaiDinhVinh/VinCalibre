package com.vincalibre.vincalibre.dto.loan;

import jakarta.validation.constraints.NotNull;

public record CheckoutRequest(
        @NotNull(message = "Copy ID is required")
        Integer copyId,

        @NotNull(message = "Member ID is required")
        Integer memberId
) {
}
