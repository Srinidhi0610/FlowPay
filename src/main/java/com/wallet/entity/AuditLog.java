package com.wallet.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * Append-only, immutable audit record for security-sensitive and financial operations.
 * Updates and deletes are blocked both at the JPA/entity level and via PostgreSQL triggers.
 */
@Entity
@Immutable
@Table(
        name = "audit_logs",
        indexes = {
                @Index(name = "idx_audit_logs_actor_user_id", columnList = "actor_user_id"),
                @Index(name = "idx_audit_logs_action", columnList = "action"),
                @Index(name = "idx_audit_logs_resource", columnList = "resource_type, resource_id"),
                @Index(name = "idx_audit_logs_correlation_id", columnList = "correlation_id"),
                @Index(name = "idx_audit_logs_created_at", columnList = "created_at")
        }
)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_user_id", updatable = false)
    private Long actorUserId;

    @NotNull(message = "Audit action is required")
    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 64, updatable = false)
    private AuditAction action;

    @NotBlank(message = "Resource type is required")
    @Size(max = 64)
    @Column(name = "resource_type", nullable = false, length = 64, updatable = false)
    private String resourceType;

    @Size(max = 100)
    @Column(name = "resource_id", length = 100, updatable = false)
    private String resourceId;

    @Size(max = 64)
    @Column(name = "correlation_id", length = 64, updatable = false)
    private String correlationId;

    @Size(max = 64)
    @Column(name = "ip_address", length = 64, updatable = false)
    private String ipAddress;

    @NotBlank
    @Size(max = 20)
    @Column(name = "outcome", nullable = false, length = 20, updatable = false)
    private String outcome = "SUCCESS";

    @Column(name = "before_state", columnDefinition = "TEXT", updatable = false)
    private String beforeState;

    @Column(name = "after_state", columnDefinition = "TEXT", updatable = false)
    private String afterState;

    @Size(max = 500)
    @Column(name = "details", length = 500, updatable = false)
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public AuditLog() {
    }

    public AuditLog(
            Long actorUserId,
            AuditAction action,
            String resourceType,
            String resourceId,
            String correlationId,
            String ipAddress,
            String outcome,
            String beforeState,
            String afterState,
            String details) {
        this.actorUserId = actorUserId;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.correlationId = correlationId;
        this.ipAddress = ipAddress;
        this.outcome = outcome != null && !outcome.isBlank() ? outcome : "SUCCESS";
        this.beforeState = beforeState;
        this.afterState = afterState;
        this.details = details;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.outcome == null || this.outcome.isBlank()) {
            this.outcome = "SUCCESS";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        throw new UnsupportedOperationException("Audit logs are immutable and cannot be modified");
    }

    @PreRemove
    protected void onRemove() {
        throw new UnsupportedOperationException("Audit logs are immutable and cannot be deleted");
    }

    public Long getId() {
        return id;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public AuditAction getAction() {
        return action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getOutcome() {
        return outcome;
    }

    public String getBeforeState() {
        return beforeState;
    }

    public String getAfterState() {
        return afterState;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AuditLog auditLog)) return false;
        return id != null && Objects.equals(id, auditLog.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
