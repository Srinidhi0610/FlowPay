package com.wallet.dto;

import com.wallet.entity.FraudCase;
import com.wallet.entity.FraudReviewStatus;
import com.wallet.entity.FraudRiskLevel;
import com.wallet.entity.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public record FraudCaseResponse(
        Long id,
        Long transferId,
        Long senderWalletId,
        Long recipientWalletId,
        BigDecimal amount,
        String currency,
        TransferStatus transferStatus,
        int riskScore,
        FraudRiskLevel riskLevel,
        List<String> triggeredRules,
        String explanation,
        FraudReviewStatus reviewStatus,
        Long reviewerId,
        Instant reviewedAt,
        String reviewDecision,
        String reviewReason,
        Instant createdAt,
        Instant updatedAt
) {
    public static FraudCaseResponse fromEntity(FraudCase fc) {
        List<String> rules = (fc.getTriggeredRules() == null || fc.getTriggeredRules().isBlank())
                ? List.of()
                : Arrays.stream(fc.getTriggeredRules().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();

        return new FraudCaseResponse(
                fc.getId(),
                fc.getTransfer().getId(),
                fc.getTransfer().getSenderWallet().getId(),
                fc.getTransfer().getRecipientWallet().getId(),
                fc.getTransfer().getAmount(),
                fc.getTransfer().getCurrency(),
                fc.getTransfer().getStatus(),
                fc.getRiskScore(),
                fc.getRiskLevel(),
                rules,
                fc.getExplanation(),
                fc.getReviewStatus(),
                fc.getReviewerId(),
                fc.getReviewedAt(),
                fc.getReviewDecision(),
                fc.getReviewReason(),
                fc.getCreatedAt(),
                fc.getUpdatedAt()
        );
    }
}
