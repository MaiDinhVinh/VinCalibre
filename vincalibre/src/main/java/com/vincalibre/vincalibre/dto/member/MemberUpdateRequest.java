package com.vincalibre.vincalibre.dto.member;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MemberUpdateRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 150, message = "Full name must not exceed 150 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Valid email is required")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        /** Leave out (null) to keep the stored number; send an empty string to remove it. */
        @Pattern(regexp = "^$|^\\+?[0-9][0-9 .()-]{6,18}[0-9]$", message = "Enter a valid phone number, or leave it empty")
        String phone
) {
}
