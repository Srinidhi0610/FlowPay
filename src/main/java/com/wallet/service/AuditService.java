package com.wallet.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.config.RequestCorrelationFilter;
import com.wallet.dto.AuditLogResponse;
import com.wallet.entity.AuditAction;
import com.wallet.entity.AuditLog;
import com.wallet.exception.AuditLogNotFoundException;
import com.wallet.repository.AuditLogRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/**
 * Append-only audit logging service.
 * Never exposes update or delete operations for audit records.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Records an audit event in the current transaction so financial state changes and their
     * audit trails commit or roll back atomically.
     */
    @Transactional
    public AuditLog record(
            Long actorUserId,
            AuditAction action,
            String resourceType,
            String resourceId,
            String outcome,
            Object beforeState,
            Object afterState,
            String details) {
        return persistAuditLog(actorUserId, action, resourceType, resourceId, outcome, beforeState, afterState, details);
    }

    /**
     * Records an audit event in a new transaction so failure events (e.g. failed logins or
     * rejected unauthorized calls) are persisted even when the calling transaction rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuditLog recordInNewTransaction(
            Long actorUserId,
            AuditAction action,
            String resourceType,
            String resourceId,
            String outcome,
            Object beforeState,
            Object afterState,
            String details) {
        return persistAuditLog(actorUserId, action, resourceType, resourceId, outcome, beforeState, afterState, details);
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> searchLogs(
            Long actorUserId,
            AuditAction action,
            String resourceType,
            String resourceId,
            String correlationId,
            Pageable pageable) {
        Pageable effectivePageable = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return auditLogRepository.search(
                actorUserId,
                action,
                normalizeBlank(resourceType),
                normalizeBlank(resourceId),
                normalizeBlank(correlationId),
                effectivePageable
        ).map(AuditLogResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public AuditLogResponse getById(Long id) {
        AuditLog auditLog = auditLogRepository.findById(id)
                .orElseThrow(() -> new AuditLogNotFoundException("Audit log not found with id: " + id));
        return AuditLogResponse.fromEntity(auditLog);
    }

    private AuditLog persistAuditLog(
            Long actorUserId,
            AuditAction action,
            String resourceType,
            String resourceId,
            String outcome,
            Object beforeState,
            Object afterState,
            String details) {
        String correlationId = RequestCorrelationFilter.getCurrentCorrelationId();
        String ipAddress = resolveClientIp();

        AuditLog entry = new AuditLog(
                actorUserId,
                action,
                resourceType,
                resourceId,
                correlationId,
                ipAddress,
                outcome,
                toJson(beforeState),
                toJson(afterState),
                truncate(details, 500)
        );

        AuditLog saved = auditLogRepository.save(entry);
        log.info("audit action={} outcome={} actorUserId={} resourceType={} resourceId={} correlationId={}",
                action, saved.getOutcome(), actorUserId, resourceType, resourceId, correlationId);
        return saved;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String str) {
            return str;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(Map.of("serializationError", e.getMessage() != null ? e.getMessage() : "unknown"));
        }
    }

    private String resolveClientIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            HttpServletRequest request = servletAttrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return truncate(forwarded.split(",")[0].trim(), 64);
            }
            return truncate(request.getRemoteAddr(), 64);
        }
        return null;
    }

    private String normalizeBlank(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
