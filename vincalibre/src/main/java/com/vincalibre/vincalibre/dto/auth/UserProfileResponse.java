package com.vincalibre.vincalibre.dto.auth;

import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import java.time.LocalDate;

public record UserProfileResponse(
        Integer accountId,
        String fullName,
        String email,
        Role role,
        AccountStatus accountStatus,
        LocalDate membershipDate
) {
    public static UserProfileResponse from(UserAccount account) {
        return new UserProfileResponse(
                account.getAccountId(),
                account.getFullName(),
                account.getEmail(),
                account.getRole(),
                account.getAccountStatus(),
                account.getMembershipDate()
        );
    }
}
