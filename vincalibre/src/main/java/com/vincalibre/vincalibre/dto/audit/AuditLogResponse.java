package com.vincalibre.vincalibre.dto.audit;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long auditId,
        Integer actorId,
        String actorName,
        String actorEmail,
        String action,
        String entityName,
        Integer recordId,
        String changeDetails,
        LocalDateTime createdAt
) {
}
