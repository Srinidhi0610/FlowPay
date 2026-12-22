package com.wallet.dto;

import java.math.BigDecimal;

public record WalletBalanceResponse(
        Long walletId,
        String currency,
        BigDecimal walletBalance,
        BigDecimal ledgerDerivedBalance,
        boolean hasLedgerEntries,
        boolean reconciled
) {}
