package com.agriconnect.backend.service;

import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.impl.ProductActivitySupport;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductActivitySupportCacheTest {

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
    void cachesPopularitySignalsWithinTtlAndRefreshesOnExpiryOrInvalidation() {
        ProductRepository productRepository = mock(ProductRepository.class);
        UUID productId = UUID.randomUUID();
        ProductRepository.ProductActivityRow row = mock(ProductRepository.ProductActivityRow.class);
        when(row.getProductId()).thenReturn(productId);
        when(row.getDistinctConsumers()).thenReturn(4L);
        when(row.getSignalWeight()).thenReturn(15L);
        when(row.getDistinctReviewers()).thenReturn(3L);
        when(row.getAvgRating()).thenReturn(4.5);

        when(productRepository.summarizePublicProductActivity()).thenReturn(List.of(row));

        MutableClock clock = new MutableClock(Instant.parse("2026-12-30T12:00:00Z"));
        ProductActivitySupport support = new ProductActivitySupport(productRepository, 3L, 30L, clock);

        Map<UUID, ProductActivitySupport.PrivacySafePopularity> first = support.loadPrivacySafePopularity();
        Map<UUID, ProductActivitySupport.PrivacySafePopularity> second = support.loadPrivacySafePopularity();

        assertThat(first.get(productId).popularityQualified()).isTrue();
        assertThat(second.get(productId).safeScore()).isEqualTo(15L);
        verify(productRepository, times(1)).summarizePublicProductActivity();

        // Advance past 30s TTL -> triggers fresh DB query
        clock.advanceSeconds(31);
        support.loadPrivacySafePopularity();
        verify(productRepository, times(2)).summarizePublicProductActivity();

        // Explicit invalidation clears cache immediately
        support.invalidatePopularityCache();
        support.loadPrivacySafePopularity();
        verify(productRepository, times(3)).summarizePublicProductActivity();
    }
}
