package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.config.DatabaseAccountsConfig;
import com.vincalibre.vincalibre.dto.auth.UserProfileResponse;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.member.AccountStatusUpdateRequest;
import com.vincalibre.vincalibre.dto.member.StaffCreateRequest;
import com.vincalibre.vincalibre.dto.member.StaffUpdateRequest;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.UserAccountRepository;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Runs as the MySQL account {@code vincalibre_admin}, the only one that may change roles. */
@Service
public class StaffAdminService {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public StaffAdminService(@Qualifier(DatabaseAccountsConfig.ADMIN) UserAccountRepository userAccountRepository,
                             PasswordEncoder passwordEncoder,
                             @Qualifier(DatabaseAccountsConfig.ADMIN) AuditService auditService) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public PageResponse<UserProfileResponse> listUsers(Role role, AccountStatus status, String query, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<UserProfileResponse> items = userAccountRepository.search(role, status, query, safeSize, safePage * safeSize)
                .stream()
                .map(UserProfileResponse::from)
                .toList();
        long total = userAccountRepository.count(role, status, query);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    @Transactional(DatabaseAccountsConfig.ADMIN_TRANSACTIONS)
    public UserProfileResponse createStaff(StaffCreateRequest request, Integer actorId) {
        if (request.role() == Role.MEMBER) {
            throw new BusinessRuleException("Use the member registration endpoint to create MEMBER accounts.");
        }
        String email = request.email().trim().toLowerCase();
        if (userAccountRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("An account with email '" + email + "' already exists.");
        }
        UserAccount account = new UserAccount(
                null,
                request.fullName().trim(),
                email,
                passwordEncoder.encode(request.password()),
                request.role(),
                AccountStatus.ACTIVE,
                LocalDate.now()
        );
        UserAccount saved = userAccountRepository.insert(account);
        auditService.recordAdminAction(actorId, "CREATE_STAFF", "user_account", saved.getAccountId(),
                Map.of("role", saved.getRole().name(), "email", saved.getEmail()));
        return UserProfileResponse.from(saved);
    }

    @Transactional(DatabaseAccountsConfig.ADMIN_TRANSACTIONS)
    public UserProfileResponse updateStaff(Integer accountId, StaffUpdateRequest request, Integer actorId) {
        UserAccount existing = userAccountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found: " + accountId));

        if (actorId.equals(accountId) && request.role() != Role.ADMIN) {
            throw new BusinessRuleException("Administrators cannot downgrade their own role.");
        }
        String email = request.email().trim().toLowerCase();
        if (userAccountRepository.existsByEmailAndIdNot(email, accountId)) {
            throw new DuplicateResourceException("An account with email '" + email + "' already exists.");
        }
        Role oldRole = existing.getRole();
        userAccountRepository.updateStaff(accountId, request.fullName().trim(), email, request.role());
        if (oldRole != request.role()) {
            auditService.recordAdminAction(actorId, "ROLE_CHANGE", "user_account", accountId,
                    Map.of("from", oldRole.name(), "to", request.role().name()));
        }
        existing.setFullName(request.fullName().trim());
        existing.setEmail(email);
        existing.setRole(request.role());
        return UserProfileResponse.from(existing);
    }

    @Transactional(DatabaseAccountsConfig.ADMIN_TRANSACTIONS)
    public UserProfileResponse updateStatus(Integer accountId, AccountStatusUpdateRequest request, Integer actorId) {
        UserAccount existing = userAccountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found: " + accountId));

        if (actorId.equals(accountId) && request.accountStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Administrators cannot suspend or deactivate their own account.");
        }
        AccountStatus oldStatus = existing.getAccountStatus();
        AccountStatus newStatus = request.accountStatus();
        if (oldStatus != newStatus) {
            userAccountRepository.updateStatus(accountId, newStatus);
            String action = switch (newStatus) {
                case SUSPENDED -> "SUSPEND";
                case ACTIVE -> "ACTIVATE";
                case INACTIVE -> "DEACTIVATE";
            };
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("from", oldStatus.name());
            details.put("to", newStatus.name());
            if (request.reason() != null && !request.reason().isBlank()) {
                details.put("reason", request.reason().trim());
            }
            auditService.recordAdminAction(actorId, action, "user_account", accountId, details);
            existing.setAccountStatus(newStatus);
        }
        return UserProfileResponse.from(existing);
    }
}
