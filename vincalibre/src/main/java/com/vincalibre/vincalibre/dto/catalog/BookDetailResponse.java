package com.vincalibre.vincalibre.dto.catalog;

import java.util.List;

public record BookDetailResponse(
        Integer bookId,
        String isbn,
        String title,
        Short publicationYear,
        Integer categoryId,
        String categoryName,
        boolean active,
        List<AuthorResponse> authors,
        int totalCopies,
        int inServiceCopies,
        int onLoanCopies,
        int availableCopies,
        int pendingReservations
) {
}
