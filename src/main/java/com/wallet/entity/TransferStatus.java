package com.wallet.entity;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum TransferStatus {
    PENDING,
    COMPLETED,
    FAILED,
    CANCELLED,
    FLAGGED,
    REVERSED;

    private static final Map<TransferStatus, Set<TransferStatus>> ALLOWED_TRANSITIONS =
            new EnumMap<>(TransferStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(PENDING, EnumSet.of(COMPLETED, FAILED, CANCELLED, FLAGGED));
        ALLOWED_TRANSITIONS.put(FLAGGED, EnumSet.of(COMPLETED, FAILED, CANCELLED));
        ALLOWED_TRANSITIONS.put(COMPLETED, EnumSet.of(REVERSED));
        ALLOWED_TRANSITIONS.put(FAILED, EnumSet.noneOf(TransferStatus.class));
        ALLOWED_TRANSITIONS.put(CANCELLED, EnumSet.noneOf(TransferStatus.class));
        ALLOWED_TRANSITIONS.put(REVERSED, EnumSet.noneOf(TransferStatus.class));
    }

    public boolean canTransitionTo(TransferStatus target) {
        if (target == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(this, Set.of()).contains(target);
    }

    public boolean isTerminal() {
        return this == FAILED || this == CANCELLED || this == REVERSED;
    }
}
