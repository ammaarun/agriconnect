package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.util.ProductSearchSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared read-only helper for privacy-gated popularity signals and bounded fuzzy candidate search.
 */
@Component
public class ProductActivitySupport {

    public static final int MAX_FUZZY_CANDIDATES = 150;

    private final ProductRepository productRepository;
    private final long minDistinctConsumers;

    public ProductActivitySupport(
            ProductRepository productRepository,
            @Value("${app.meko.privacy.min-distinct-consumers:3}") long minDistinctConsumers) {
        this.productRepository = productRepository;
        this.minDistinctConsumers = Math.max(2L, minDistinctConsumers);
    }

    public Map<UUID, PrivacySafePopularity> loadPrivacySafePopularity() {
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
        return map;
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
