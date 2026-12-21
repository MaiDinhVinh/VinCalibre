package com.vincalibre.vincalibre.model;

import java.time.LocalDateTime;

public class AuditLog {

    private Long auditId;
    private Integer actorId;
    private String action;
    private String entityName;
    private Integer recordId;
    private String changeDetails;
    private LocalDateTime createdAt;

    public AuditLog() {
    }

    public AuditLog(Long auditId, Integer actorId, String action, String entityName,
                    Integer recordId, String changeDetails, LocalDateTime createdAt) {
        this.auditId = auditId;
        this.actorId = actorId;
        this.action = action;
        this.entityName = entityName;
        this.recordId = recordId;
        this.changeDetails = changeDetails;
        this.createdAt = createdAt;
    }

    public Long getAuditId() { return auditId; }
    public void setAuditId(Long auditId) { this.auditId = auditId; }

    public Integer getActorId() { return actorId; }
    public void setActorId(Integer actorId) { this.actorId = actorId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getEntityName() { return entityName; }
    public void setEntityName(String entityName) { this.entityName = entityName; }

    public Integer getRecordId() { return recordId; }
    public void setRecordId(Integer recordId) { this.recordId = recordId; }

    public String getChangeDetails() { return changeDetails; }
    public void setChangeDetails(String changeDetails) { this.changeDetails = changeDetails; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
