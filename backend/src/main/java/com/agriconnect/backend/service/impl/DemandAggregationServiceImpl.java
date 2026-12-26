package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CategoryDemandSignalResponse;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.SearchTopicDailyCountRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Aggregates marketplace demand at category/farming-type level with distinct-contributor
 * k-anonymity enforcement, persistent windowed search topics, and zero user/farm PII.
 */
@Service
public class DemandAggregationServiceImpl implements DemandAggregationService {

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("10");
    private static final int TOPIC_WINDOW_DAYS = 30;
    private static final Set<String> STOP_WORDS = Set.of(
            "find", "show", "need", "want", "looking", "fresh", "please", "some", "best", "good",
            "recommend", "suggest", "products", "produce", "from", "with", "that", "this", "what",
            "redacted", "email", "phone", "pin", "address", "token", "name", "ref", "farms", "farm",
            "payment", "secret", "order", "user");

    private final OrderItemRepository orderItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final SearchTopicDailyCountRepository searchTopicRepository;
    private final PiiSanitizerService piiSanitizerService;
    private final int minDistinctConsumers;
    private final int minDistinctFarms;
    private final int minDistinctFarmsRegional;

    @Autowired
    public DemandAggregationServiceImpl(
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            CartItemRepository cartItemRepository,
            ProductRepository productRepository,
            SearchTopicDailyCountRepository searchTopicRepository,
            PiiSanitizerService piiSanitizerService,
            @Value("${app.meko.privacy.min-distinct-consumers:3}") int minDistinctConsumers,
            @Value("${app.meko.privacy.min-distinct-farms:2}") int minDistinctFarms,
            @Value("${app.meko.privacy.min-distinct-farms-regional:3}") int minDistinctFarmsRegional) {
        this.orderItemRepository = orderItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.searchTopicRepository = searchTopicRepository;
        this.piiSanitizerService = piiSanitizerService;
        this.minDistinctConsumers = Math.max(1, minDistinctConsumers);
        this.minDistinctFarms = Math.max(1, minDistinctFarms);
        this.minDistinctFarmsRegional = Math.max(2, minDistinctFarmsRegional);
    }

    @Override
    @Transactional
    public void recordSanitizedSearchTopic(String sanitizedPrompt) {
        if (sanitizedPrompt == null || sanitizedPrompt.isBlank()) {
            return;
        }
        String clean = piiSanitizerService.sanitize(sanitizedPrompt).toLowerCase(Locale.ROOT);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Arrays.stream(clean.split("[^a-z]+"))
                .filter(token -> token.length() >= 3 && token.length() <= 60 && !STOP_WORDS.contains(token))
                .distinct()
                .limit(3)
                .forEach(token -> searchTopicRepository.incrementDailyTopic(token, today));
    }

    @Override
    @Transactional(readOnly = true)
    public DemandSnapshot buildAnonymizedDemandSnapshot() {
        Map<String, MutableAggregate> buckets = new LinkedHashMap<>();

        for (OrderItemRepository.DemandCategoryRow row :
                orderItemRepository.summarizeDemandByCategoryAndFarmingType(OrderStatus.CANCELLED)) {
            MutableAggregate agg = bucketFor(buckets, row.getCategoryName(), row.getFarmingType());
            agg.orderCount += row.getOrderCount();
            if (row.getTotalQuantity() != null) {
                agg.orderedQty = agg.orderedQty.add(row.getTotalQuantity());
            }
            agg.distinctConsumers = Math.max(agg.distinctConsumers, row.getDistinctConsumers());
        }

        for (WishlistItemRepository.WishlistInterestRow row :
                wishlistItemRepository.summarizeWishlistByCategoryAndFarmingType()) {
            MutableAggregate agg = bucketFor(buckets, row.getCategoryName(), row.getFarmingType());
            agg.wishlistCount += row.getItemCount();
            agg.distinctConsumers = Math.max(agg.distinctConsumers, row.getDistinctConsumers());
        }

        for (CartItemRepository.CartInterestRow row :
                cartItemRepository.summarizeCartByCategoryAndFarmingType()) {
            MutableAggregate agg = bucketFor(buckets, row.getCategoryName(), row.getFarmingType());
            agg.cartCount += row.getItemCount();
            agg.distinctConsumers = Math.max(agg.distinctConsumers, row.getDistinctConsumers());
        }

        for (ProductRepository.CategorySupplyRow row :
                productRepository.summarizeSupplyByCategoryAndFarmingType(ApprovalStatus.APPROVED, LOW_STOCK_THRESHOLD)) {
            MutableAggregate agg = bucketFor(buckets, row.getCategoryName(), row.getFarmingType());
            agg.activeProducts += row.getProductCount();
            agg.lowStockProducts += row.getLowStockCount();
            agg.distinctFarmers = Math.max(agg.distinctFarmers, row.getDistinctFarmers());
        }

        List<CategoryDemandSignalResponse> signals = buckets.values().stream()
                .map(this::toSignalResponse)
                .sorted(Comparator.comparingLong(this::demandScore).reversed()
                        .thenComparing(CategoryDemandSignalResponse::categoryName)
                        .thenComparing(CategoryDemandSignalResponse::farmingType))
                .limit(12)
                .toList();

        LocalDate since = LocalDate.now(ZoneOffset.UTC).minusDays(TOPIC_WINDOW_DAYS);
        List<String> topTopics = searchTopicRepository
                .findTopTopicsSince(since, minDistinctConsumers, PageRequest.of(0, 6))
                .stream()
                .map(row -> row.getSanitizedTopic() + " (" + row.getTotalCount() + " anonymized queries, 30d)")
                .toList();

        List<String> regionalSupplyHints = productRepository
                .summarizeRegionalSupplyByState(ApprovalStatus.APPROVED, minDistinctFarmsRegional)
                .stream()
                .limit(8)
                .map(r -> r.getStateName() + ": " + r.getCategoryName() + " (" + r.getDistinctFarmers() + "+ farms)")
                .toList();

        String markdown = buildSanitizedMarkdown(signals, topTopics, regionalSupplyHints);
        return new DemandSnapshot(signals, topTopics, piiSanitizerService.sanitize(markdown));
    }

    private MutableAggregate bucketFor(Map<String, MutableAggregate> buckets,
                                       String categoryName,
                                       FarmingType farmingType) {
        String type = farmingType != null ? farmingType.name() : FarmingType.CONVENTIONAL.name();
        String key = categoryName + "::" + type;
        return buckets.computeIfAbsent(key, k -> new MutableAggregate(categoryName, type));
    }

    private long demandScore(CategoryDemandSignalResponse s) {
        return (s.orderCount() * 5L) + (s.cartCount() * 3L) + (s.wishlistCount() * 2L) + s.lowStockProductCount();
    }

    private CategoryDemandSignalResponse toSignalResponse(MutableAggregate a) {
        boolean hasDemandActivity = (a.orderCount + a.cartCount + a.wishlistCount) > 0;
        boolean consumerAllowed = !hasDemandActivity || a.distinctConsumers >= minDistinctConsumers;
        boolean supplyAllowed = a.activeProducts == 0 || a.distinctFarmers >= minDistinctFarms;
        boolean suppressed = !consumerAllowed || !supplyAllowed;

        long safeOrderCount = consumerAllowed ? a.orderCount : 0L;
        BigDecimal safeOrderedQty = consumerAllowed ? a.orderedQty : BigDecimal.ZERO;
        long safeWishlistCount = consumerAllowed ? a.wishlistCount : 0L;
        long safeCartCount = consumerAllowed ? a.cartCount : 0L;
        long safeDistinctConsumers = consumerAllowed ? a.distinctConsumers : 0L;

        long safeActiveProducts = supplyAllowed ? a.activeProducts : 0L;
        long safeLowStockProducts = supplyAllowed ? a.lowStockProducts : 0L;
        long safeDistinctFarmers = supplyAllowed ? a.distinctFarmers : 0L;

        long score = (safeOrderCount * 5L) + (safeCartCount * 3L) + (safeWishlistCount * 2L);
        String strength = suppressed
                ? "SUPPRESSED_LOW_K"
                : (score >= 10 ? "HIGH" : (score >= 3 ? "MEDIUM" : "EMERGING"));

        String recommendation;
        if (!consumerAllowed && !supplyAllowed) {
            recommendation = "Low contributor count (<" + minDistinctConsumers + " buyers, <" + minDistinctFarms
                    + " farms) — granular counts suppressed for privacy.";
        } else if (!consumerAllowed) {
            recommendation = "Low distinct buyer count (<" + minDistinctConsumers
                    + ") — buyer demand metrics suppressed to protect individual privacy.";
        } else if (!supplyAllowed) {
            recommendation = "Single-farm category listing (<" + minDistinctFarms
                    + " farms) — supply count suppressed to protect farm identity.";
        } else if (safeLowStockProducts > 0 && score > 0) {
            recommendation = "Active buyer demand with low inventory — prioritize harvest restock and highlight freshness.";
        } else if (score > 0 && safeActiveProducts == 0) {
            recommendation = "Unmet consumer interest with zero active listings — strong opportunity to list new produce.";
        } else if (FarmingType.ORGANIC.name().equals(a.farmingType) && score > 0) {
            recommendation = "Sustained organic buyer interest — feature organic certification and farm story in campaigns.";
        } else if (safeLowStockProducts > 0) {
            recommendation = "Low stock alert on active listings — replenish quantity to prevent missed orders.";
        } else {
            recommendation = "Steady catalog availability — use value bundles or seasonal promotions to grow conversion.";
        }

        return new CategoryDemandSignalResponse(
                a.categoryName,
                a.farmingType,
                safeOrderCount,
                safeOrderedQty,
                safeWishlistCount,
                safeCartCount,
                safeDistinctConsumers,
                safeDistinctFarmers,
                safeActiveProducts,
                safeLowStockProducts,
                strength,
                recommendation,
                suppressed
        );
    }

    private String buildSanitizedMarkdown(List<CategoryDemandSignalResponse> signals,
                                          List<String> topTopics,
                                          List<String> regionalSupplyHints) {
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        StringBuilder sb = new StringBuilder();
        sb.append("# AgriConnect Approved Consumer Demand Brief (").append(todayUtc).append(")\n\n");
        sb.append("- Schema-Version: 2.0\n");
        sb.append("- Rolling-Window: ").append(TOPIC_WINDOW_DAYS).append("d\n");
        sb.append("- Privacy-Thresholds: minDistinctConsumers=").append(minDistinctConsumers)
                .append(", minDistinctFarms=").append(minDistinctFarms)
                .append(", minDistinctRegionalFarms=").append(minDistinctFarmsRegional).append("\n");
        sb.append("- Privacy Notice: Strictly aggregated at category/farming-type and coarse state level. ")
                .append("Low-contributor buckets are suppressed; contains zero personal or single-farm identifiers.\n\n");

        if (signals.isEmpty()) {
            sb.append("- No active marketplace order or product signals recorded yet.\n");
        } else {
            sb.append("## Category Demand & Supply Signals\n");
            for (CategoryDemandSignalResponse s : signals) {
                if (s.privacySuppressed()) {
                    sb.append(String.format("- **%s (%s)** | Status: %s -> %s\n",
                            s.categoryName(),
                            s.farmingType(),
                            s.demandStrength(),
                            s.recommendation()));
                } else {
                    sb.append(String.format("- **%s (%s)** | Strength: %s | Orders: %d (Qty: %s) | Cart: %d | Wishlist: %d | Active Listings: %d (Low Stock: %d) -> %s\n",
                            s.categoryName(),
                            s.farmingType(),
                            s.demandStrength(),
                            s.orderCount(),
                            s.orderedQuantity(),
                            s.cartCount(),
                            s.wishlistCount(),
                            s.activeProductCount(),
                            s.lowStockProductCount(),
                            s.recommendation()));
                }
            }
        }

        if (!regionalSupplyHints.isEmpty()) {
            sb.append("\n## Coarse State-Level Supply Availability (k >= ")
                    .append(minDistinctFarmsRegional).append(" Farms)\n");
            for (String hint : regionalSupplyHints) {
                sb.append("- ").append(hint).append('\n');
            }
        }

        if (!topTopics.isEmpty()) {
            sb.append("\n## Anonymized Consumer Search Intent Keywords (30d Window)\n");
            for (String topic : topTopics) {
                sb.append("- ").append(topic).append('\n');
            }
        }
        return sb.toString();
    }

    private static final class MutableAggregate {
        final String categoryName;
        final String farmingType;
        long orderCount;
        BigDecimal orderedQty = BigDecimal.ZERO;
        long wishlistCount;
        long cartCount;
        long distinctConsumers;
        long distinctFarmers;
        long activeProducts;
        long lowStockProducts;

        MutableAggregate(String categoryName, String farmingType) {
            this.categoryName = categoryName;
            this.farmingType = farmingType;
        }
    }
}
