package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.util.ProductSearchSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Shared read-only helper for privacy-gated popularity signals (with bounded short-TTL caching)
 * and bounded fuzzy candidate search.
 */
@Component
public class ProductActivitySupport {

    public static final int MAX_FUZZY_CANDIDATES = 150;

    private record CachedPopularity(Map<UUID, PrivacySafePopularity> data, Instant expiresAt) {
    }

    private final ProductRepository productRepository;
    private final long minDistinctConsumers;
    private final long popularityCacheSeconds;
    private final Clock clock;
    private final AtomicReference<CachedPopularity> popularityCache = new AtomicReference<>();
    private final Object cacheRefreshLock = new Object();

    public ProductActivitySupport(
            ProductRepository productRepository,
            long minDistinctConsumers) {
        this(productRepository, minDistinctConsumers, 30L, Clock.systemUTC());
    }

    @Autowired
    public ProductActivitySupport(
            ProductRepository productRepository,
            @Value("${app.meko.privacy.min-distinct-consumers:3}") long minDistinctConsumers,
            @Value("${app.intelligence.popularity-cache-seconds:30}") long popularityCacheSeconds) {
        this(productRepository, minDistinctConsumers, popularityCacheSeconds, Clock.systemUTC());
    }

    public ProductActivitySupport(
            ProductRepository productRepository,
            long minDistinctConsumers,
            long popularityCacheSeconds,
            Clock clock) {
        this.productRepository = productRepository;
        this.minDistinctConsumers = Math.max(2L, minDistinctConsumers);
        this.popularityCacheSeconds = Math.max(0L, popularityCacheSeconds);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public Map<UUID, PrivacySafePopularity> loadPrivacySafePopularity() {
        boolean readWriteTransaction = TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        if (popularityCacheSeconds <= 0 || readWriteTransaction) {
            return queryAndSummarizePopularity();
        }

        Instant now = Instant.now(clock);
        CachedPopularity current = popularityCache.get();
        if (current != null && current.expiresAt().isAfter(now)) {
            return current.data();
        }

        synchronized (cacheRefreshLock) {
            now = Instant.now(clock);
            current = popularityCache.get();
            if (current != null && current.expiresAt().isAfter(now)) {
                return current.data();
            }
            Map<UUID, PrivacySafePopularity> fresh = queryAndSummarizePopularity();
            popularityCache.set(new CachedPopularity(fresh, now.plusSeconds(popularityCacheSeconds)));
            return fresh;
        }
    }

    public void invalidatePopularityCache() {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    popularityCache.set(null);
                }
            });
        } else {
            popularityCache.set(null);
        }
    }

    private Map<UUID, PrivacySafePopularity> queryAndSummarizePopularity() {
        List<ProductRepository.ProductActivityRow> rows = productRepository.summarizePublicProductActivity();
        Map<UUID, PrivacySafePopularity> map = new HashMap<>(rows.size());
        for (ProductRepository.ProductActivityRow row : rows) {
            boolean popQualified = row.getDistinctConsumers() >= minDistinctConsumers && row.getSignalWeight() > 0;
            boolean ratingQualified = row.getDistinctReviewers() >= minDistinctConsumers && row.getAvgRating() > 0;
            map.put(row.getProductId(), new PrivacySafePopularity(
                    popQualified,
                    popQualified ? row.getSignalWeight() : 0L,
                    ratingQualified,
                    ratingQualified ? row.getAvgRating() : 0.0));
        }
        return Map.copyOf(map);
    }

    public List<ScoredProduct> findBoundedFuzzyMatches(
            UUID categoryId,
            String categorySlug,
            java.math.BigDecimal minPrice,
            java.math.BigDecimal maxPrice,
            com.agriconnect.backend.enums.FarmingType farmingType,
            Boolean inStockOnly,
            String normalizedSearch,
            List<String> tokens) {
        if (normalizedSearch == null || normalizedSearch.length() < 3 || tokens.isEmpty()) {
            return List.of();
        }
        List<Product> candidates = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        null, categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly),
                PageRequest.of(0, MAX_FUZZY_CANDIDATES, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        return candidates.stream()
                .map(product -> new ScoredProduct(
                        product,
                        ProductSearchSupport.scoreProduct(product, normalizedSearch, tokens, true)))
                .filter(item -> item.score().score() > 0)
                .sorted(Comparator.comparingInt((ScoredProduct item) -> item.score().score()).reversed()
                        .thenComparing(item -> item.product().getCreatedAt(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(item -> item.product().getId()))
                .toList();
    }

    public long getMinDistinctConsumers() {
        return minDistinctConsumers;
    }

    public record PrivacySafePopularity(
            boolean popularityQualified,
            long safeScore,
            boolean topRatedQualified,
            double safeAvgRating) {
        public static final PrivacySafePopularity SUPPRESSED =
                new PrivacySafePopularity(false, 0L, false, 0.0);
    }

    public record ScoredProduct(Product product, ProductSearchSupport.SearchScore score) {
    }
}
