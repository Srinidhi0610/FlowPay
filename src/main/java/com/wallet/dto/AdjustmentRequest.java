package com.wallet.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Controlled administrative adjustment executed through double-entry accounting
 * against the system treasury/settlement wallet.
 */
public record AdjustmentRequest(
        @NotNull(message = "Target wallet ID is required")
        Long targetWalletId,

        @NotNull(message = "Direction is required (CREDIT or DEBIT)")
        AdjustmentDirection direction,

        @NotNull(message = "Adjustment amount is required")
        @DecimalMin(value = "0.0001", message = "Adjustment amount must be greater than zero")
        BigDecimal amount,

        @NotBlank(message = "Currency code is required")
        @Size(min = 3, max = 3, message = "Currency code must be exactly 3 characters")
        String currency,

        @NotBlank(message = "Adjustment reason is required")
        @Size(max = 255, message = "Adjustment reason must not exceed 255 characters")
        String reason,

        @NotBlank(message = "Idempotency key is required")
        @Size(max = 100, message = "Idempotency key must not exceed 100 characters")
        String idempotencyKey
) {
    public enum AdjustmentDirection {
        CREDIT,
        DEBIT
    }
}
