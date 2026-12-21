package com.vincalibre.vincalibre.dto.report;

public record PopularBookResponse(
        int popularityRank,
        Integer bookId,
        String title,
        String isbn,
        String categoryName,
        long totalLoans,
        int availableCopies
) {
}
