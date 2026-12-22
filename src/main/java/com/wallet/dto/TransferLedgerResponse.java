package com.wallet.dto;

import java.math.BigDecimal;
import java.util.List;

public record TransferLedgerResponse(
        Long transferId,
        BigDecimal totalDebits,
        BigDecimal totalCredits,
        boolean balanced,
        List<LedgerEntryResponse> entries
) {}
