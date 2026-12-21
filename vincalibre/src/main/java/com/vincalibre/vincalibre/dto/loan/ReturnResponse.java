package com.vincalibre.vincalibre.dto.loan;

public record ReturnResponse(
        LoanResponse loan,
        boolean hasPendingReservation,
        Integer nextReservedMemberId
) {
}
