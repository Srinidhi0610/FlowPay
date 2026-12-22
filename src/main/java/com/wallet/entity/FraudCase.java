package com.wallet.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
        name = "fraud_cases",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_fraud_cases_transfer", columnNames = "transfer_id")
        },
        indexes = {
                @Index(name = "idx_fraud_cases_risk_level", columnList = "risk_level"),
                @Index(name = "idx_fraud_cases_review_status", columnList = "review_status"),
                @Index(name = "idx_fraud_cases_created_at", columnList = "created_at")
        }
)
public class FraudCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_fraud_cases_transfer"))
    private Transfer transfer;

    @Min(0)
    @Column(name = "risk_score", nullable = false)
    private int riskScore;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 20)
    private FraudRiskLevel riskLevel;

    @NotBlank
    @Column(name = "triggered_rules", nullable = false, columnDefinition = "TEXT")
    private String triggeredRules;

    @NotBlank
    @Size(max = 1000)
    @Column(name = "explanation", nullable = false, length = 1000)
    private String explanation;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 20)
    private FraudReviewStatus reviewStatus = FraudReviewStatus.OPEN;

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Size(max = 20)
    @Column(name = "review_decision", length = 20)
    private String reviewDecision;

    @Size(max = 500)
    @Column(name = "review_reason", length = 500)
    private String reviewReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public FraudCase() {
    }

    public FraudCase(Transfer transfer,
                     int riskScore,
                     FraudRiskLevel riskLevel,
                     String triggeredRules,
                     String explanation) {
        this.transfer = transfer;
        this.riskScore = riskScore;
        this.riskLevel = riskLevel;
        this.triggeredRules = triggeredRules;
        this.explanation = explanation;
        this.reviewStatus = FraudReviewStatus.OPEN;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        this.updatedAt = this.createdAt;
        if (this.reviewStatus == null) {
            this.reviewStatus = FraudReviewStatus.OPEN;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Transfer getTransfer() {
        return transfer;
    }

    public int getRiskScore() {
        return riskScore;
    }

    public FraudRiskLevel getRiskLevel() {
        return riskLevel;
    }

    public String getTriggeredRules() {
        return triggeredRules;
    }

    public String getExplanation() {
        return explanation;
    }

    public FraudReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public void setReviewStatus(FraudReviewStatus reviewStatus) {
        this.reviewStatus = reviewStatus;
    }

    public Long getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(Long reviewerId) {
        this.reviewerId = reviewerId;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public String getReviewDecision() {
        return reviewDecision;
    }

    public void setReviewDecision(String reviewDecision) {
        this.reviewDecision = reviewDecision;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public void setReviewReason(String reviewReason) {
        this.reviewReason = reviewReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FraudCase that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
