package com.manageros.core.auth;

import com.manageros.core.common.error.RateLimitedException;
import com.manageros.core.common.time.TimeService;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sliding-window limiter for failed authentication attempts (per account and per client address).
 * In-memory by design for the single-instance initial release; documented as a scaling limitation.
 */
@Component
public class LoginRateLimiter {

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
    private final AuthProperties properties;
    private final TimeService time;

    public LoginRateLimiter(AuthProperties properties, TimeService time) {
        this.properties = properties;
        this.time = time;
    }

    public void checkAllowed(String... keys) {
        Instant cutoff = time.now().minus(properties.loginAttemptWindow());
        for (String key : keys) {
            Deque<Instant> deque = failures.get(key);
            if (deque == null) {
                continue;
            }
            synchronized (deque) {
                while (!deque.isEmpty() && deque.peekFirst().isBefore(cutoff)) {
                    deque.pollFirst();
                }
                if (deque.size() >= limitFor(key)) {
                    throw new RateLimitedException("too-many-attempts", "Too many attempts. Please try again later.");
                }
            }
        }
    }

    public void recordFailure(String... keys) {
        Instant now = time.now();
        for (String key : keys) {
            Deque<Instant> deque = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
            synchronized (deque) {
                deque.addLast(now);
            }
        }
    }

    public void reset(String key) {
        failures.remove(key);
    }

    private int limitFor(String key) {
        // Address-based keys get a higher ceiling so that a shared NAT does not lock out everyone.
        return key.startsWith("ip:") ? properties.maxLoginAttempts() * 4 : properties.maxLoginAttempts();
    }

    @Scheduled(fixedDelay = 600_000)
    void evictStale() {
        Instant cutoff = time.now().minus(properties.loginAttemptWindow());
        failures.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast().isBefore(cutoff);
            }
        });
    }
}
