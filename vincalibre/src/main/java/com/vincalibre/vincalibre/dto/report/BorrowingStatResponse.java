package com.vincalibre.vincalibre.dto.report;

public record BorrowingStatResponse(
        String period,
        long totalCheckouts,
        long totalReturns,
        long lateReturns
) {
}
