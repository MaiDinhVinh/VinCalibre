package com.vincalibre.vincalibre.dto.reservation;

import jakarta.validation.constraints.NotNull;

public record ReservationRequest(
        @NotNull(message = "Book ID is required")
        Integer bookId,

        /**
         * Optional for MEMBER role (always derived from authenticated user).
         * Required when a LIBRARIAN or ADMIN places a reservation on behalf of a member.
         */
        Integer memberId
) {
}
