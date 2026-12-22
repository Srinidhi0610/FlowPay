package com.wallet.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * Append-only record of every transfer lifecycle status transition.
 */
@Entity
@Immutable
@Table(
        name = "transfer_status_history",
        indexes = {
                @Index(name = "idx_transfer_history_transfer_id", columnList = "transfer_id")
        }
)
public class TransferStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_transfer_history_transfer"))
    private Transfer transfer;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, updatable = false)
    private TransferStatus fromStatus;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20, updatable = false)
    private TransferStatus toStatus;

    @Size(max = 500)
    @Column(name = "reason", length = 500, updatable = false)
    private String reason;

    @Column(name = "changed_by_user_id", updatable = false)
    private Long changedByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public TransferStatusHistory() {
    }

    public TransferStatusHistory(Transfer transfer,
                                 TransferStatus fromStatus,
                                 TransferStatus toStatus,
                                 String reason,
                                 Long changedByUserId) {
        this.transfer = transfer;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason;
        this.changedByUserId = changedByUserId;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        throw new UnsupportedOperationException("Transfer status history records are immutable");
    }

    @PreRemove
    protected void onRemove() {
        throw new UnsupportedOperationException("Transfer status history records are immutable");
    }

    public Long getId() {
        return id;
    }

    public Transfer getTransfer() {
        return transfer;
    }

    public TransferStatus getFromStatus() {
        return fromStatus;
    }

    public TransferStatus getToStatus() {
        return toStatus;
    }

    public String getReason() {
        return reason;
    }

    public Long getChangedByUserId() {
        return changedByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TransferStatusHistory that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
