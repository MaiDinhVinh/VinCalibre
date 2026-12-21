package com.vincalibre.vincalibre.security;

import com.vincalibre.vincalibre.model.enums.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static CustomUserDetails currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails details)) {
            throw new IllegalStateException("No authenticated user in SecurityContext");
        }
        return details;
    }

    public static Integer currentUserId() {
        return currentUser().getAccountId();
    }

    public static boolean isStaff(CustomUserDetails user) {
        return user.getRole() == Role.ADMIN || user.getRole() == Role.LIBRARIAN;
    }
}
