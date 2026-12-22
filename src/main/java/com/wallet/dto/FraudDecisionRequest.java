package com.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FraudDecisionRequest(
        @NotBlank(message = "Review reason is required")
        @Size(max = 500, message = "Review reason must not exceed 500 characters")
        String reason
) {}
