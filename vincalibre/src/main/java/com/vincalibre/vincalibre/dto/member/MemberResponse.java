package com.vincalibre.vincalibre.dto.member;

import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import java.time.LocalDate;

public record MemberResponse(
        Integer accountId,
        String fullName,
        String email,
        String phone,
        Role role,
        AccountStatus accountStatus,
        LocalDate membershipDate,
        int activeLoansCount,
        int overdueLoansCount
) {
    public static MemberResponse from(UserAccount account, String phone, int activeLoansCount, int overdueLoansCount) {
        return new MemberResponse(
                account.getAccountId(),
                account.getFullName(),
                account.getEmail(),
                phone,
                account.getRole(),
                account.getAccountStatus(),
                account.getMembershipDate(),
                activeLoansCount,
                overdueLoansCount
        );
    }
}
