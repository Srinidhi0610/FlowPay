package com.wallet.service;

import com.wallet.entity.FraudRiskLevel;

import java.util.List;

/**
 * Deterministic, explainable result of evaluating a transfer against fraud rules.
 */
public record FraudEvaluationResult(
        int riskScore,
        FraudRiskLevel riskLevel,
        List<String> triggeredRules,
        String explanation,
        boolean shouldFlag
) {}
