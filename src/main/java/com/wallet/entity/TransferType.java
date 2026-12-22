package com.wallet.entity;

/**
 * Classifies the accounting origin of a transfer.
 */
public enum TransferType {
    P2P,
    DEPOSIT,
    REVERSAL,
    ADJUSTMENT
}
