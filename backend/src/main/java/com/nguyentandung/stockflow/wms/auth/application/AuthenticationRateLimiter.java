package com.nguyentandung.stockflow.wms.auth.application;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AuthenticationRateLimiter {
    private static final long WINDOW = Duration.ofMinutes(1).toNanos();
    private static final int MAX_ADDRESSES = 10_000;
    private final AccountProtectionProperties settings;
    private final Map<String, Integer> logins = new HashMap<>();
    private final Map<String, Integer> refreshes = new HashMap<>();
    private long windowStart = System.nanoTime();

    public AuthenticationRateLimiter(AccountProtectionProperties settings) {
        this.settings = settings;
    }

    public void checkLogin(String address) {
        check(logins, address, settings.loginPerMinute());
    }

    public void checkRefresh(String address) {
        check(refreshes, address, settings.refreshPerMinute());
    }

    private synchronized void check(Map<String, Integer> attempts, String address, int limit) {
        long now = System.nanoTime();
        if (now - windowStart >= WINDOW) {
            logins.clear();
            refreshes.clear();
            windowStart = now;
        }
        int count = attempts.getOrDefault(address, 0);
        if (count >= limit || (count == 0 && attempts.size() >= MAX_ADDRESSES)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        attempts.put(address, count + 1);
    }
}
