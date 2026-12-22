package com.wallet.exception;

public class LedgerImbalanceException extends RuntimeException {

    public LedgerImbalanceException(String message) {
        super(message);
    }
}
