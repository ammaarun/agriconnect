package com.agriconnect.backend.util;

import com.agriconnect.backend.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Lightweight bounded fixed-window rate limiter supporting both authenticated user UUIDs
 * and sanitized client keys/IPs across AI, authentication, and media upload endpoints.
 */
@Component
public class InMemoryUserRateLimiter {

    private static final int MAX_TRACKED_KEYS = 4_000;
    private static final int MAX_KEY_LENGTH = 96;
    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("[^a-zA-Z0-9.:_-]");

    private record WindowCounter(Instant expiresAt, AtomicInteger count) {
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
        checkAllowed(userId.toString(), scope, maxRequestsPerWindow, windowSeconds);
    }

    public void checkAllowed(UUID userId, String scope, int limit, long windowSecs) {
        if (userId == null) {
            return;
        }
        checkAllowed(userId.toString(), scope, limit, windowSecs);
    }

    public void checkAllowed(String rawKey, String scope, int limit, long windowSecs) {
        int safeLimit = Math.max(1, limit);
        long safeWindow = Math.max(1L, windowSecs);
        String normalizedScope = sanitizeSegment(scope, "default");
        String normalizedSubject = sanitizeSegment(rawKey, "anonymous");
        String key = normalizedScope + ":" + normalizedSubject;

        Instant now = Instant.now(clock);
        if (counters.size() >= MAX_TRACKED_KEYS && !counters.containsKey(key)) {
            pruneExpired(now);
            if (counters.size() >= MAX_TRACKED_KEYS) {
                key = normalizedScope + ":_overflow";
            }
        }

        WindowCounter updated = counters.compute(key, (k, existing) -> {
            if (existing == null || !existing.expiresAt().isAfter(now)) {
                return new WindowCounter(now.plusSeconds(safeWindow), new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });

        if (updated.count().get() > safeLimit) {
            throw new RateLimitExceededException(
                    "Too many requests. Please wait a moment before trying again.");
        }
    }

    public int trackedEntryCount() {
        return counters.size();
    }

    public void clearAll() {
        counters.clear();
    }

    private void pruneExpired(Instant now) {
        counters.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    }

    private String sanitizeSegment(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String cleaned = SAFE_KEY_PATTERN.matcher(value.trim().toLowerCase(Locale.ROOT)).replaceAll("_");
        if (cleaned.isEmpty()) {
            return fallback;
        }
        return cleaned.length() > MAX_KEY_LENGTH ? cleaned.substring(0, MAX_KEY_LENGTH) : cleaned;
    }
}
