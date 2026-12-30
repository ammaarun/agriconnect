package com.agriconnect.backend.util;

import com.agriconnect.backend.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InMemoryUserRateLimiterTest {

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant start) {
            this.current = new AtomicReference<>(start);
        }

        private void advanceSeconds(long seconds) {
            current.updateAndGet(t -> t.plusSeconds(seconds));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    @Test
    void enforcesPerUserWindowLimitsAndResetsAfterWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-29T12:00:00Z"));
        InMemoryUserRateLimiter limiter = new InMemoryUserRateLimiter(2, 60, clock);

        UUID farmerA = UUID.randomUUID();
        UUID farmerB = UUID.randomUUID();

        assertDoesNotThrow(() -> limiter.checkAllowed(farmerA, "ai"));
        assertDoesNotThrow(() -> limiter.checkAllowed(farmerA, "ai"));
        assertThrows(RateLimitExceededException.class, () -> limiter.checkAllowed(farmerA, "ai"));

        // Different user and different scope remain unaffected
        assertDoesNotThrow(() -> limiter.checkAllowed(farmerB, "ai"));
        assertDoesNotThrow(() -> limiter.checkAllowed(farmerA, "listing"));

        // Window expiry resets counter cleanly
        clock.advanceSeconds(61);
        assertDoesNotThrow(() -> limiter.checkAllowed(farmerA, "ai"));

        // String-key throttling & expiration
        assertDoesNotThrow(() -> limiter.checkAllowed("127.0.0.1", "auth-login", 2, 10));
        assertDoesNotThrow(() -> limiter.checkAllowed("127.0.0.1", "auth-login", 2, 10));
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkAllowed("127.0.0.1", "auth-login", 2, 10));
        clock.advanceSeconds(11);
        assertDoesNotThrow(() -> limiter.checkAllowed("127.0.0.1", "auth-login", 2, 10));
    }
}
