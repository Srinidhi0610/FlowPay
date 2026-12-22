package com.wallet.dto;

import com.wallet.entity.AuditAction;
import com.wallet.entity.AuditLog;

import java.time.Instant;

public record AuditLogResponse(
        Long id,
        Long actorUserId,
        AuditAction action,
        String resourceType,
        String resourceId,
        String correlationId,
        String ipAddress,
        String outcome,
        String beforeState,
        String afterState,
        String details,
        Instant createdAt
) {
    public static AuditLogResponse fromEntity(AuditLog log) {
        if (log == null) {
            return null;
        }
        return new AuditLogResponse(
                log.getId(),
                log.getActorUserId(),
                log.getAction(),
                log.getResourceType(),
                log.getResourceId(),
                log.getCorrelationId(),
                log.getIpAddress(),
                log.getOutcome(),
                log.getBeforeState(),
                log.getAfterState(),
                log.getDetails(),
                log.getCreatedAt()
        );
    }
}
