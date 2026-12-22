package com.wallet.dto;

import com.wallet.entity.ReconciliationRun;
import com.wallet.entity.ReconciliationStatus;
import com.wallet.entity.ReconciliationType;

import java.math.BigDecimal;
import java.time.Instant;

public record ReconciliationRunResponse(
        Long id,
        ReconciliationType reconciliationType,
        ReconciliationStatus executionStatus,
        Long triggeredByUserId,
        int totalRecordsChecked,
        int discrepancyCount,
        BigDecimal totalDebits,
        BigDecimal totalCredits,
        BigDecimal totalWalletBalances,
        BigDecimal totalLedgerBalances,
        String summary,
        Instant startedAt,
        Instant completedAt
) {
    public static ReconciliationRunResponse fromEntity(ReconciliationRun run) {
        return new ReconciliationRunResponse(
                run.getId(),
                run.getReconciliationType(),
                run.getExecutionStatus(),
                run.getTriggeredByUserId(),
                run.getTotalRecordsChecked(),
                run.getDiscrepancyCount(),
                run.getTotalDebits(),
                run.getTotalCredits(),
                run.getTotalWalletBalances(),
                run.getTotalLedgerBalances(),
                run.getSummary(),
                run.getStartedAt(),
                run.getCompletedAt()
        );
    }
}
