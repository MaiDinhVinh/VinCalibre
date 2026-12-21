package com.vincalibre.vincalibre.dto.report;

public record DashboardSummaryResponse(
        long totalMembers,
        long activeMembers,
        long totalBooks,
        long activeBooks,
        long totalCopies,
        long availableCopies,
        long activeLoans,
        long overdueLoans,
        long pendingReservations
) {
}
