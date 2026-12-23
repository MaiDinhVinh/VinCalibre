package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.member.AccountStatusUpdateRequest;
import com.vincalibre.vincalibre.dto.member.MemberCreateRequest;
import com.vincalibre.vincalibre.dto.member.MemberResponse;
import com.vincalibre.vincalibre.dto.member.MemberUpdateRequest;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ForbiddenOperationException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.LoanRepository;
import com.vincalibre.vincalibre.repository.MemberPhoneRepository;
import com.vincalibre.vincalibre.repository.UserAccountRepository;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import com.vincalibre.vincalibre.security.SecurityUtils;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberService {

    private final UserAccountRepository userAccountRepository;
    private final LoanRepository loanRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final MemberPhoneRepository memberPhoneRepository;

    public MemberService(UserAccountRepository userAccountRepository,
                         LoanRepository loanRepository,
                         PasswordEncoder passwordEncoder,
                         AuditService auditService,
                         MemberPhoneRepository memberPhoneRepository) {
        this.userAccountRepository = userAccountRepository;
        this.loanRepository = loanRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.memberPhoneRepository = memberPhoneRepository;
    }

    public PageResponse<MemberResponse> search(AccountStatus status, String query, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<MemberResponse> items = userAccountRepository.search(Role.MEMBER, status, query, safeSize, safePage * safeSize)
                .stream()
                .map(this::toResponse)
                .toList();
        long total = userAccountRepository.count(Role.MEMBER, status, query);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    public MemberResponse findById(Integer memberId, CustomUserDetails requester) {
        if (!SecurityUtils.isStaff(requester) && !requester.getAccountId().equals(memberId)) {
            throw new ForbiddenOperationException("Members may only view their own account details.");
        }
        UserAccount account = requireMember(memberId);
        return toResponse(account);
    }

    @Transactional
    public MemberResponse register(MemberCreateRequest request, Integer actorId) {
        String email = request.email().trim().toLowerCase();
        if (userAccountRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("An account with email '" + email + "' already exists.");
        }
        UserAccount account = new UserAccount(
                null,
                request.fullName().trim(),
                email,
                passwordEncoder.encode(request.password()),
                Role.MEMBER,
                AccountStatus.ACTIVE,
                LocalDate.now()
        );
        UserAccount saved = userAccountRepository.insert(account);
        if (request.phone() != null && !request.phone().isBlank()) {
            memberPhoneRepository.save(saved.getAccountId(), request.phone().trim());
        }
        auditService.recordAdminAction(actorId, "REGISTER_MEMBER", "user_account", saved.getAccountId(),
                Map.of("email", saved.getEmail()));
        return toResponse(saved);
    }

    @Transactional
    public MemberResponse update(Integer memberId, MemberUpdateRequest request) {
        UserAccount existing = requireMember(memberId);
        String email = request.email().trim().toLowerCase();
        if (userAccountRepository.existsByEmailAndIdNot(email, memberId)) {
            throw new DuplicateResourceException("An account with email '" + email + "' already exists.");
        }
        String fullName = request.fullName().trim();
        userAccountRepository.updateProfile(memberId, fullName, email);
        if (request.phone() != null) {
            if (request.phone().isBlank()) {
                memberPhoneRepository.clear(memberId);
            } else {
                memberPhoneRepository.save(memberId, request.phone().trim());
            }
        }
        existing.setFullName(fullName);
        existing.setEmail(email);
        return toResponse(existing);
    }

    @Transactional
    public MemberResponse updateStatus(Integer memberId, AccountStatusUpdateRequest request, Integer actorId) {
        UserAccount existing = requireMember(memberId);
        AccountStatus oldStatus = existing.getAccountStatus();
        AccountStatus newStatus = request.accountStatus();

        if (oldStatus != newStatus) {
            userAccountRepository.updateStatus(memberId, newStatus);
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
            auditService.recordAdminAction(actorId, action, "user_account", memberId, details);
            existing.setAccountStatus(newStatus);
        }
        return toResponse(existing);
    }

    private UserAccount requireMember(Integer memberId) {
        UserAccount account = userAccountRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found: " + memberId));
        if (account.getRole() != Role.MEMBER) {
            throw new ResourceNotFoundException("Member not found: " + memberId);
        }
        return account;
    }

    private MemberResponse toResponse(UserAccount account) {
        int active = loanRepository.countActiveByMember(account.getAccountId());
        int overdue = loanRepository.countOverdueByMember(account.getAccountId());
        return MemberResponse.from(account, memberPhoneRepository.find(account.getAccountId()).orElse(null), active, overdue);
    }
}
