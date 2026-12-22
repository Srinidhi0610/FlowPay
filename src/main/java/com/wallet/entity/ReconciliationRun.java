package com.wallet.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
        name = "reconciliation_runs",
        indexes = {
                @Index(name = "idx_recon_runs_started_at", columnList = "started_at"),
                @Index(name = "idx_recon_runs_status", columnList = "execution_status")
        }
)
public class ReconciliationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "reconciliation_type", nullable = false, length = 30)
    private ReconciliationType reconciliationType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "execution_status", nullable = false, length = 20)
    private ReconciliationStatus executionStatus;

    @Column(name = "triggered_by_user_id")
    private Long triggeredByUserId;

    @Column(name = "total_records_checked", nullable = false)
    private int totalRecordsChecked;

    @Column(name = "discrepancy_count", nullable = false)
    private int discrepancyCount;

    @Column(name = "total_debits", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalDebits = BigDecimal.ZERO.setScale(4);

    @Column(name = "total_credits", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalCredits = BigDecimal.ZERO.setScale(4);

    @Column(name = "total_wallet_balances", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalWalletBalances = BigDecimal.ZERO.setScale(4);

    @Column(name = "total_ledger_balances", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalLedgerBalances = BigDecimal.ZERO.setScale(4);

    @Size(max = 1000)
    @Column(name = "summary", length = 1000)
    private String summary;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public ReconciliationRun() {
    }

    public ReconciliationRun(ReconciliationType type, Long triggeredByUserId) {
        this.reconciliationType = type;
        this.executionStatus = ReconciliationStatus.COMPLETED;
        this.triggeredByUserId = triggeredByUserId;
        this.startedAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.startedAt == null) {
            this.startedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public ReconciliationType getReconciliationType() {
        return reconciliationType;
    }

    public ReconciliationStatus getExecutionStatus() {
        return executionStatus;
    }

    public void setExecutionStatus(ReconciliationStatus executionStatus) {
        this.executionStatus = executionStatus;
    }

    public Long getTriggeredByUserId() {
        return triggeredByUserId;
    }

    public int getTotalRecordsChecked() {
        return totalRecordsChecked;
    }

    public void setTotalRecordsChecked(int totalRecordsChecked) {
        this.totalRecordsChecked = totalRecordsChecked;
    }

    public int getDiscrepancyCount() {
        return discrepancyCount;
    }

    public void setDiscrepancyCount(int discrepancyCount) {
        this.discrepancyCount = discrepancyCount;
    }

    public BigDecimal getTotalDebits() {
        return totalDebits;
    }

    public void setTotalDebits(BigDecimal totalDebits) {
        this.totalDebits = totalDebits;
    }

    public BigDecimal getTotalCredits() {
        return totalCredits;
    }

    public void setTotalCredits(BigDecimal totalCredits) {
        this.totalCredits = totalCredits;
    }

    public BigDecimal getTotalWalletBalances() {
        return totalWalletBalances;
    }

    public void setTotalWalletBalances(BigDecimal totalWalletBalances) {
        this.totalWalletBalances = totalWalletBalances;
    }

    public BigDecimal getTotalLedgerBalances() {
        return totalLedgerBalances;
    }

    public void setTotalLedgerBalances(BigDecimal totalLedgerBalances) {
        this.totalLedgerBalances = totalLedgerBalances;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReconciliationRun that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
