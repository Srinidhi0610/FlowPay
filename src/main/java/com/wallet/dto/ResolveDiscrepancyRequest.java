package com.wallet.dto;

import com.wallet.entity.DiscrepancyResolutionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResolveDiscrepancyRequest(
        @NotNull(message = "Resolution status is required (INVESTIGATING or RESOLVED)")
        DiscrepancyResolutionStatus status,

        @NotBlank(message = "Resolution note is required")
        @Size(max = 500, message = "Resolution note must not exceed 500 characters")
        String note
) {}
