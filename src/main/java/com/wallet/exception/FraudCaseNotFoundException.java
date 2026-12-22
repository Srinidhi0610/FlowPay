package com.wallet.exception;

public class FraudCaseNotFoundException extends RuntimeException {

    public FraudCaseNotFoundException(String message) {
        super(message);
    }
}
