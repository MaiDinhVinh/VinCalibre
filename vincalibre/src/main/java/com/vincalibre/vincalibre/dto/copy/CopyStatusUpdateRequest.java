package com.vincalibre.vincalibre.dto.copy;

import com.vincalibre.vincalibre.model.enums.CopyStatus;
import jakarta.validation.constraints.NotNull;

public record CopyStatusUpdateRequest(
        @NotNull(message = "Copy status is required")
        CopyStatus copyStatus
) {
}
