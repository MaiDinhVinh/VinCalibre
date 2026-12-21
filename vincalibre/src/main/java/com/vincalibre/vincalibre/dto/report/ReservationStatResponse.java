package com.vincalibre.vincalibre.dto.report;

import java.util.List;

public record ReservationStatResponse(
        long totalReservations,
        long pendingCount,
        long fulfilledCount,
        long cancelledCount,
        double fulfillmentRatePercent,
        List<TopReservedBook> topReservedBooks
) {
    public record TopReservedBook(
            int rank,
            Integer bookId,
            String title,
            long reservationCount,
            long pendingCount
    ) {
    }
}
