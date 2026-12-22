package com.wallet.dto;

import com.wallet.entity.TransferStatus;
import com.wallet.entity.TransferStatusHistory;

import java.time.Instant;

public record TransferStatusHistoryResponse(
        Long id,
        Long transferId,
        TransferStatus fromStatus,
        TransferStatus toStatus,
        String reason,
        Long changedByUserId,
        Instant createdAt
) {
    public static TransferStatusHistoryResponse fromEntity(TransferStatusHistory h) {
        return new TransferStatusHistoryResponse(
                h.getId(),
                h.getTransfer().getId(),
                h.getFromStatus(),
                h.getToStatus(),
                h.getReason(),
                h.getChangedByUserId(),
                h.getCreatedAt()
        );
    }
}
