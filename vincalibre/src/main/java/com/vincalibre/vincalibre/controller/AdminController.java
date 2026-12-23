package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.config.DatabaseAccountsConfig;
import com.vincalibre.vincalibre.dto.audit.AuditLogResponse;
import com.vincalibre.vincalibre.dto.auth.UserProfileResponse;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.member.AccountStatusUpdateRequest;
import com.vincalibre.vincalibre.dto.member.StaffCreateRequest;
import com.vincalibre.vincalibre.dto.member.StaffUpdateRequest;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.AuditService;
import com.vincalibre.vincalibre.service.StaffAdminService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final StaffAdminService staffAdminService;
    private final AuditService auditService;

    public AdminController(StaffAdminService staffAdminService,
                           @Qualifier(DatabaseAccountsConfig.ADMIN) AuditService auditService) {
        this.staffAdminService = staffAdminService;
        this.auditService = auditService;
    }

    @GetMapping("/users")
    public PageResponse<UserProfileResponse> users(@RequestParam(required = false) Role role,
                                                   @RequestParam(required = false) AccountStatus status,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return staffAdminService.listUsers(role, status, q, page, size);
    }

    @PostMapping("/users")
    public ResponseEntity<UserProfileResponse> create(@Valid @RequestBody StaffCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(staffAdminService.createStaff(request, SecurityUtils.currentUserId()));
    }

    @PutMapping("/users/{id}")
    public UserProfileResponse update(@PathVariable Integer id, @Valid @RequestBody StaffUpdateRequest request) {
        return staffAdminService.updateStaff(id, request, SecurityUtils.currentUserId());
    }

    @PatchMapping("/users/{id}/status")
    public UserProfileResponse updateStatus(@PathVariable Integer id,
                                            @Valid @RequestBody AccountStatusUpdateRequest request) {
        return staffAdminService.updateStatus(id, request, SecurityUtils.currentUserId());
    }

    @GetMapping("/audit-logs")
    public PageResponse<AuditLogResponse> auditLogs(
            @RequestParam(required = false) Integer actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) Integer recordId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return auditService.search(actorId, action, entityName, recordId, from, to, page, size);
    }
}
