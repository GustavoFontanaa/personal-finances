package com.personalfinance.auth;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginRateLimiter {

    private final int maxAttempts;
    private final Duration window;
    private final Map<String, Deque<Instant>> attemptsByKey = new ConcurrentHashMap<>();

    public LoginRateLimiter(AppProperties properties) {
        this.maxAttempts = Math.max(3, properties.security().loginMaxAttempts());
        this.window = Duration.ofMinutes(Math.max(1, properties.security().loginWindowMinutes()));
    }

    public boolean isBlocked(String key) {
        Deque<Instant> queue = attemptsByKey.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            pruneOld(queue);
            return queue.size() >= maxAttempts;
        }
    }

    public void recordFailure(String key) {
        Deque<Instant> queue = attemptsByKey.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            pruneOld(queue);
            queue.addLast(Instant.now());
        }
    }

    public void clear(String key) {
        attemptsByKey.remove(key);
    }

    private void pruneOld(Deque<Instant> queue) {
        Instant cutoff = Instant.now().minus(window);
        while (!queue.isEmpty() && queue.peekFirst().isBefore(cutoff)) {
            queue.removeFirst();
        }
    }
}
