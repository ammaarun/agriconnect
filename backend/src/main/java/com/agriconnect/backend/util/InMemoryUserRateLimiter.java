package com.agriconnect.backend.util;

import com.agriconnect.backend.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight bounded per-user fixed-window rate limiter for AI/intelligence endpoints.
 */
@Component
public class InMemoryUserRateLimiter {

    private static final int MAX_TRACKED_KEYS = 2_000;

    private record WindowCounter(Instant windowStart, AtomicInteger count) {
    }

    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();
    private final int maxRequestsPerWindow;
    private final long windowSeconds;
    private final Clock clock;

    @Autowired
    public InMemoryUserRateLimiter(
            @Value("${app.intelligence.ai-rate-limit-per-minute:30}") int maxRequestsPerWindow,
            @Value("${app.intelligence.ai-rate-limit-window-seconds:60}") long windowSeconds) {
        this(maxRequestsPerWindow, windowSeconds, Clock.systemUTC());
    }

    public InMemoryUserRateLimiter(int maxRequestsPerWindow, long windowSeconds, Clock clock) {
        this.maxRequestsPerWindow = Math.max(1, maxRequestsPerWindow);
        this.windowSeconds = Math.max(1L, windowSeconds);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public void checkAllowed(UUID userId, String scope) {
        if (userId == null) {
            return;
        }
        Instant now = Instant.now(clock);
        if (counters.size() > MAX_TRACKED_KEYS) {
            pruneExpired(now);
        }

        String key = scope + ":" + userId;
        WindowCounter updated = counters.compute(key, (k, existing) -> {
            if (existing == null || !existing.windowStart().plusSeconds(windowSeconds).isAfter(now)) {
                return new WindowCounter(now, new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });

        if (updated.count().get() > maxRequestsPerWindow) {
            throw new RateLimitExceededException(
                    "Too many intelligence requests. Please wait a moment before trying again.");
        }
    }

    public void clearAll() {
        counters.clear();
    }

    private void pruneExpired(Instant now) {
        counters.entrySet().removeIf(entry ->
                !entry.getValue().windowStart().plusSeconds(windowSeconds).isAfter(now));
    }
}
