package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Serves the Thymeleaf pages. Every page except /login requires a signed-in session and the
 * page-level role rules in SecurityConfig (pageSecurityFilterChain).
 *
 * <p>What a page shows is decided on the server from the account role (see {@link #roles}), so
 * markup for sections or navigation links the role may not use is never sent to the browser. The
 * data behind every page is additionally protected by the role rules on the /api/** endpoints.
 *
 * <ul>
 *   <li>Member: dashboard (member section), catalog, reservations</li>
 *   <li>Librarian: dashboard (librarian section), catalog, copies, circulation, reservations, members</li>
 *   <li>Admin: everything a librarian can see, plus the admin dashboard section, staff accounts and audit log</li>
 * </ul>
 */
@Controller
public class PageController {

    /** Adds role flags used by the Thymeleaf templates (null-safe for the anonymous /login page). */
    @ModelAttribute
    public void roles(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Role role = (auth != null && auth.getPrincipal() instanceof CustomUserDetails details)
                ? details.getRole() : null;
        boolean staff = role == Role.LIBRARIAN || role == Role.ADMIN;
        model.addAttribute("showMember", role == Role.MEMBER);
        model.addAttribute("showLibrarian", staff);
        model.addAttribute("showAdmin", role == Role.ADMIN);
        model.addAttribute("showStaff", staff);
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard() {
        return "dashboard";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/catalog")
    public String catalog() {
        return "catalog";
    }

    @GetMapping("/copies")
    public String copies() {
        return "copies";
    }

    @GetMapping("/circulation")
    public String circulation() {
        return "circulation";
    }

    @GetMapping("/reservations")
    public String reservations() {
        return "reservations";
    }

    @GetMapping("/members")
    public String members() {
        return "members";
    }

    @GetMapping("/staff")
    public String staff() {
        return "staff";
    }

    @GetMapping("/audit-log")
    public String auditLog() {
        return "audit";
    }
}
