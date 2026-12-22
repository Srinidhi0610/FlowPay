package com.wallet.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
        name = "reconciliation_discrepancies",
        indexes = {
                @Index(name = "idx_recon_disc_run_id", columnList = "reconciliation_run_id"),
                @Index(name = "idx_recon_disc_severity", columnList = "severity"),
                @Index(name = "idx_recon_disc_resolution", columnList = "resolution_status")
        }
)
public class ReconciliationDiscrepancy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reconciliation_run_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_recon_disc_run"))
    private ReconciliationRun reconciliationRun;

    @NotBlank
    @Size(max = 50)
    @Column(name = "discrepancy_type", nullable = false, length = 50, updatable = false)
    private String discrepancyType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 20, updatable = false)
    private DiscrepancySeverity severity;

    @NotBlank
    @Size(max = 40)
    @Column(name = "resource_type", nullable = false, length = 40, updatable = false)
    private String resourceType;

    @Column(name = "resource_id", updatable = false)
    private Long resourceId;

    @Column(name = "expected_amount", precision = 19, scale = 4, updatable = false)
    private BigDecimal expectedAmount;

    @Column(name = "actual_amount", precision = 19, scale = 4, updatable = false)
    private BigDecimal actualAmount;

    @Column(name = "difference_amount", precision = 19, scale = 4, updatable = false)
    private BigDecimal differenceAmount;

    @NotBlank
    @Size(max = 1000)
    @Column(name = "description", nullable = false, length = 1000, updatable = false)
    private String description;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "resolution_status", nullable = false, length = 20)
    private DiscrepancyResolutionStatus resolutionStatus = DiscrepancyResolutionStatus.OPEN;

    @Column(name = "resolved_by_user_id")
    private Long resolvedByUserId;

    @Size(max = 500)
    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ReconciliationDiscrepancy() {
    }

    public ReconciliationDiscrepancy(ReconciliationRun reconciliationRun,
                                     String discrepancyType,
                                     DiscrepancySeverity severity,
                                     String resourceType,
                                     Long resourceId,
                                     BigDecimal expectedAmount,
                                     BigDecimal actualAmount,
                                     BigDecimal differenceAmount,
                                     String description) {
        this.reconciliationRun = reconciliationRun;
        this.discrepancyType = discrepancyType;
        this.severity = severity;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.expectedAmount = expectedAmount;
        this.actualAmount = actualAmount;
        this.differenceAmount = differenceAmount;
        this.description = description;
        this.resolutionStatus = DiscrepancyResolutionStatus.OPEN;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.resolutionStatus == null) {
            this.resolutionStatus = DiscrepancyResolutionStatus.OPEN;
        }
    }

    public Long getId() {
        return id;
    }

    public ReconciliationRun getReconciliationRun() {
        return reconciliationRun;
    }

    public String getDiscrepancyType() {
        return discrepancyType;
    }

    public DiscrepancySeverity getSeverity() {
        return severity;
    }

    public String getResourceType() {
        return resourceType;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public BigDecimal getExpectedAmount() {
        return expectedAmount;
    }

    public BigDecimal getActualAmount() {
        return actualAmount;
    }

    public BigDecimal getDifferenceAmount() {
        return differenceAmount;
    }

    public String getDescription() {
        return description;
    }

    public DiscrepancyResolutionStatus getResolutionStatus() {
        return resolutionStatus;
    }

    public void setResolutionStatus(DiscrepancyResolutionStatus resolutionStatus) {
        this.resolutionStatus = resolutionStatus;
    }

    public Long getResolvedByUserId() {
        return resolvedByUserId;
    }

    public void setResolvedByUserId(Long resolvedByUserId) {
        this.resolvedByUserId = resolvedByUserId;
    }

    public String getResolutionNote() {
        return resolutionNote;
    }

    public void setResolutionNote(String resolutionNote) {
        this.resolutionNote = resolutionNote;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReconciliationDiscrepancy that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
