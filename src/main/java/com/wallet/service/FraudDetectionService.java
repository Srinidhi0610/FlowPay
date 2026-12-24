package com.wallet.service;

import com.wallet.config.FraudDetectionProperties;
import com.wallet.entity.FraudRiskLevel;
import com.wallet.entity.TransferType;
import com.wallet.entity.Wallet;
import com.wallet.repository.TransferRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Modular, deterministic rule-based fraud detection and risk scoring engine.
 * Evaluates a candidate transfer before any ledger postings occur.
 */
@Service
public class FraudDetectionService {

    public static final String RULE_LARGE_AMOUNT = "LARGE_AMOUNT";
    public static final String RULE_HIGH_VELOCITY = "HIGH_VELOCITY";
    public static final String RULE_RAPID_SUCCESSION = "RAPID_SUCCESSION";
    public static final String RULE_REPEATED_RECIPIENT = "REPEATED_RECIPIENT";
    public static final String RULE_DAILY_LIMIT_EXCEEDED = "DAILY_LIMIT_EXCEEDED";
    public static final String RULE_REPEATED_FAILED_ATTEMPTS = "REPEATED_FAILED_ATTEMPTS";

    private static final int SCORE_LARGE_AMOUNT = 45;
    private static final int SCORE_HIGH_VELOCITY = 30;
    private static final int SCORE_RAPID_SUCCESSION = 25;
    private static final int SCORE_REPEATED_RECIPIENT = 25;
    private static final int SCORE_DAILY_LIMIT_EXCEEDED = 40;
    private static final int SCORE_REPEATED_FAILED_ATTEMPTS = 35;

    private final TransferRepository transferRepository;
    private final FraudDetectionProperties properties;

    public FraudDetectionService(TransferRepository transferRepository,
                                 FraudDetectionProperties properties) {
        this.transferRepository = transferRepository;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public FraudEvaluationResult evaluate(Wallet senderWallet,
                                          Wallet recipientWallet,
                                          BigDecimal amount,
                                          Instant evaluationTime) {
        if (!properties.isEnabled()) {
            return new FraudEvaluationResult(0, FraudRiskLevel.LOW, List.of(), "Fraud detection disabled", false);
        }

        Instant now = evaluationTime != null ? evaluationTime : Instant.now();
        int score = 0;
        List<String> triggered = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        // Rule 1: Unusually large transaction amount
        if (amount.compareTo(properties.getLargeAmountThreshold()) >= 0) {
            score += SCORE_LARGE_AMOUNT;
            triggered.add(RULE_LARGE_AMOUNT);
            reasons.add(String.format("Amount %s exceeds large transaction threshold %s",
                    amount.toPlainString(), properties.getLargeAmountThreshold().toPlainString()));
        }

        // Rule 2: Multiple transactions within short velocity window
        Instant velocitySince = now.minus(Duration.ofMinutes(properties.getVelocityWindowMinutes()));
        long recentCount = transferRepository.countRecentBySenderWallet(
                senderWallet.getId(), TransferType.P2P, velocitySince);
        if (recentCount >= properties.getVelocityMaxCount()) {
            score += SCORE_HIGH_VELOCITY;
            triggered.add(RULE_HIGH_VELOCITY);
            reasons.add(String.format("%d transfers in last %d minutes (threshold: %d)",
                    recentCount, properties.getVelocityWindowMinutes(), properties.getVelocityMaxCount()));
        }

        // Rule 3: Rapid successive transfers from same wallet
        Instant rapidSince = now.minus(Duration.ofSeconds(properties.getRapidSuccessionSeconds()));
        long rapidCount = transferRepository.countRecentBySenderWallet(
                senderWallet.getId(), TransferType.P2P, rapidSince);
        if (rapidCount >= properties.getRapidSuccessionCount()) {
            score += SCORE_RAPID_SUCCESSION;
            triggered.add(RULE_RAPID_SUCCESSION);
            reasons.add(String.format("%d transfers in last %d seconds (threshold: %d)",
                    rapidCount, properties.getRapidSuccessionSeconds(), properties.getRapidSuccessionCount()));
        }

        // Rule 4: Repeated transfers to the same recipient
        Instant recipientSince = now.minus(Duration.ofMinutes(properties.getRepeatedRecipientWindowMinutes()));
        long repeatedCount = transferRepository.countRecentBySenderAndRecipient(
                senderWallet.getId(), recipientWallet.getId(), TransferType.P2P, recipientSince);
        if (repeatedCount >= properties.getRepeatedRecipientCount()) {
            score += SCORE_REPEATED_RECIPIENT;
            triggered.add(RULE_REPEATED_RECIPIENT);
            reasons.add(String.format("%d transfers to wallet #%d in last %d minutes (threshold: %d)",
                    repeatedCount, recipientWallet.getId(),
                    properties.getRepeatedRecipientWindowMinutes(), properties.getRepeatedRecipientCount()));
        }

        // Rule 5: Daily cumulative outflow limit
        Instant daySince = now.minus(Duration.ofHours(24));
        BigDecimal recentSum = transferRepository.sumRecentOutgoingBySenderWallet(
                senderWallet.getId(), TransferType.P2P, daySince);
        BigDecimal projectedTotal = (recentSum != null ? recentSum : BigDecimal.ZERO).add(amount);
        if (projectedTotal.compareTo(properties.getDailyLimitThreshold()) > 0) {
            score += SCORE_DAILY_LIMIT_EXCEEDED;
            triggered.add(RULE_DAILY_LIMIT_EXCEEDED);
            reasons.add(String.format("24h outgoing total %s exceeds daily limit %s",
                    projectedTotal.toPlainString(), properties.getDailyLimitThreshold().toPlainString()));
        }

        // Rule 6: Repeated failed transactions
        Instant failedSince = now.minus(Duration.ofMinutes(properties.getFailedAttemptsWindowMinutes()));
        long failedCount = transferRepository.countRecentFailedBySenderWallet(senderWallet.getId(), failedSince)
                + transferRepository.countRecentRefusedAttempts(String.valueOf(senderWallet.getId()), failedSince);
        if (failedCount >= properties.getFailedAttemptsThreshold()) {
            score += SCORE_REPEATED_FAILED_ATTEMPTS;
            triggered.add(RULE_REPEATED_FAILED_ATTEMPTS);
            reasons.add(String.format("%d failed transfers in last %d minutes (threshold: %d)",
                    failedCount, properties.getFailedAttemptsWindowMinutes(), properties.getFailedAttemptsThreshold()));
        }

        FraudRiskLevel level;
        if (score >= properties.getHighRiskScoreThreshold()) {
            level = FraudRiskLevel.HIGH;
        } else if (score >= properties.getMediumRiskScoreThreshold()) {
            level = FraudRiskLevel.MEDIUM;
        } else {
            level = FraudRiskLevel.LOW;
        }

        boolean shouldFlag = level == FraudRiskLevel.MEDIUM || level == FraudRiskLevel.HIGH;
        String explanation = reasons.isEmpty()
                ? "No fraud rules triggered"
                : String.join("; ", reasons);

        return new FraudEvaluationResult(score, level, triggered, explanation, shouldFlag);
    }
}
