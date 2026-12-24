package com.wallet.security;

import com.wallet.exception.TooManyLoginAttemptsException;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits failed logins per account-and-address, per account and per address.
 * Counters are held in memory, so each application instance counts separately.
 */
@Component
public class LoginRateLimiter {

    private static final long WINDOW_NANOS = Duration.ofMinutes(15).toNanos();
    private static final int MAX_PER_ACCOUNT_AND_ADDRESS = 5;
    private static final int MAX_PER_ACCOUNT = 20;
    private static final int MAX_PER_ADDRESS = 100;
    private static final int PRUNE_SIZE = 10_000;

    private record Window(long startedAt, int failures) {
        boolean expired(long now) {
            return now - startedAt > WINDOW_NANOS;
        }
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public void assertAllowed(String email) {
        String address = clientAddress();
        if (failures("pair:" + email + "|" + address) >= MAX_PER_ACCOUNT_AND_ADDRESS
                || failures("account:" + email) >= MAX_PER_ACCOUNT
                || failures("address:" + address) >= MAX_PER_ADDRESS) {
            throw new TooManyLoginAttemptsException();
        }
    }

    public void recordFailure(String email) {
        String address = clientAddress();
        if (windows.size() > PRUNE_SIZE) {
            long now = System.nanoTime();
            windows.values().removeIf(window -> window.expired(now));
        }
        increment("pair:" + email + "|" + address);
        increment("account:" + email);
        increment("address:" + address);
    }

    public void recordSuccess(String email) {
        windows.remove("pair:" + email + "|" + clientAddress());
    }

    private int failures(String key) {
        Window window = windows.get(key);
        return window == null || window.expired(System.nanoTime()) ? 0 : window.failures();
    }

    private void increment(String key) {
        long now = System.nanoTime();
        windows.compute(key, (k, window) -> window == null || window.expired(now)
                ? new Window(now, 1)
                : new Window(window.startedAt(), window.failures() + 1));
    }

    private static String clientAddress() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest().getRemoteAddr()
                : "local";
    }
}
