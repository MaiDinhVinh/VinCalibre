package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.config.JsonUtils;
import com.vincalibre.vincalibre.dto.audit.AuditLogResponse;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.repository.AuditLogRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Handles administrative audit entries and audit log retrieval.
 * Loan, reservation, and book_copy status audit entries are created automatically
 * by MySQL triggers in {@code objects.sql} and are NOT duplicated here.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public void recordAdminAction(Integer actorId, String action, String entityName,
                                  Integer recordId, Map<String, Object> details) {
        String json = (details == null || details.isEmpty()) ? null : JsonUtils.toJsonObject(details);
        auditLogRepository.insert(actorId, action, entityName, recordId, json);
    }

    public PageResponse<AuditLogResponse> search(Integer actorId, String action, String entityName,
                                                 Integer recordId, LocalDate fromDate, LocalDate toDate,
                                                 int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<AuditLogResponse> items = auditLogRepository.search(
                actorId, action, entityName, recordId, fromDate, toDate, safeSize, safePage * safeSize);
        long total = auditLogRepository.count(actorId, action, entityName, recordId, fromDate, toDate);
        return PageResponse.of(items, safePage, safeSize, total);
    }
}
