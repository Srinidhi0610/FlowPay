package com.wallet.dto;

import com.wallet.entity.DiscrepancyResolutionStatus;
import com.wallet.entity.DiscrepancySeverity;
import com.wallet.entity.ReconciliationDiscrepancy;

import java.math.BigDecimal;
import java.time.Instant;

public record ReconciliationDiscrepancyResponse(
        Long id,
        Long reconciliationRunId,
        String discrepancyType,
        DiscrepancySeverity severity,
        String resourceType,
        Long resourceId,
        BigDecimal expectedAmount,
        BigDecimal actualAmount,
        BigDecimal differenceAmount,
        String description,
        DiscrepancyResolutionStatus resolutionStatus,
        Long resolvedByUserId,
        String resolutionNote,
        Instant resolvedAt,
        Instant createdAt
) {
    public static ReconciliationDiscrepancyResponse fromEntity(ReconciliationDiscrepancy d) {
        return new ReconciliationDiscrepancyResponse(
                d.getId(),
                d.getReconciliationRun().getId(),
                d.getDiscrepancyType(),
                d.getSeverity(),
                d.getResourceType(),
                d.getResourceId(),
                d.getExpectedAmount(),
                d.getActualAmount(),
                d.getDifferenceAmount(),
                d.getDescription(),
                d.getResolutionStatus(),
                d.getResolvedByUserId(),
                d.getResolutionNote(),
                d.getResolvedAt(),
                d.getCreatedAt()
        );
    }
}
