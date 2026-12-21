package com.vincalibre.vincalibre.dto.loan;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record LoanResponse(
        Integer loanId,
        Integer copyId,
        String inventoryCode,
        Integer bookId,
        String bookTitle,
        Integer memberId,
        String memberName,
        String memberEmail,
        Integer issuedBy,
        String issuedByName,
        LocalDateTime checkoutDate,
        LocalDate dueDate,
        LocalDateTime returnDate,
        short renewalCount,
        boolean overdue,
        long daysOverdue
) {
}
