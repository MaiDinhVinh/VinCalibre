package com.vincalibre.vincalibre.dto.copy;

import com.vincalibre.vincalibre.model.enums.CopyStatus;

public record BookCopyResponse(
        Integer copyId,
        Integer bookId,
        String bookTitle,
        String inventoryCode,
        String shelfLocation,
        CopyStatus copyStatus,
        boolean onLoan,
        String availabilityStatus
) {
    public static String deriveAvailability(CopyStatus status, boolean onLoan) {
        if (status != CopyStatus.IN_SERVICE) {
            return status.name();
        }
        return onLoan ? "ON_LOAN" : "AVAILABLE";
    }
}
