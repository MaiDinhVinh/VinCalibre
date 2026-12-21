package com.vincalibre.vincalibre.dto.member;

import com.vincalibre.vincalibre.model.enums.AccountStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AccountStatusUpdateRequest(
        @NotNull(message = "Account status is required")
        AccountStatus accountStatus,

        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason
) {
}
