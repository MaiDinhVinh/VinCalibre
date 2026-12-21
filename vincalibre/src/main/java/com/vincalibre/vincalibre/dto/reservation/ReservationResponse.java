package com.vincalibre.vincalibre.dto.reservation;

import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import java.time.LocalDateTime;

public record ReservationResponse(
        Integer reservationId,
        Integer bookId,
        String bookTitle,
        Integer memberId,
        String memberName,
        String memberEmail,
        LocalDateTime createdAt,
        ReservationStatus status,
        LocalDateTime fulfilledAt,
        Integer queuePosition
) {
}
