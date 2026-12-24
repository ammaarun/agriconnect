package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CategoryDemandSignalResponse;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Aggregates marketplace demand strictly at category/farming-type level without any user PII.
 */
@Service
public class DemandAggregationServiceImpl implements DemandAggregationService {

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("10");
    private static final int MAX_TRACKED_TOPICS = 40;
    private static final Set<String> STOP_WORDS = Set.of(
            "find", "show", "need", "want", "looking", "fresh", "please", "some", "best", "good",
            "recommend", "suggest", "products", "produce", "from", "with", "that", "this", "what",
            "redacted", "email", "phone", "pin", "address", "token", "name", "ref", "farms", "farm");

    private final OrderItemRepository orderItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final PiiSanitizerService piiSanitizerService;
    private final ConcurrentHashMap<String, LongAdder> searchTopicCounts = new ConcurrentHashMap<>();

    public DemandAggregationServiceImpl(OrderItemRepository orderItemRepository,
                                        WishlistItemRepository wishlistItemRepository,
                                        CartItemRepository cartItemRepository,
                                        ProductRepository productRepository,
                                        PiiSanitizerService piiSanitizerService) {
        this.orderItemRepository = orderItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.piiSanitizerService = piiSanitizerService;
    }

    @Override
    public void recordSanitizedSearchTopic(String sanitizedPrompt) {
        if (sanitizedPrompt == null || sanitizedPrompt.isBlank()) {
            return;
        }
        String clean = piiSanitizerService.sanitize(sanitizedPrompt).toLowerCase(Locale.ROOT);
        Arrays.stream(clean.split("[^a-z]+"))
                .filter(token -> token.length() >= 3 && !STOP_WORDS.contains(token))
                .limit(3)
                .forEach(token -> {
                    if (searchTopicCounts.size() < MAX_TRACKED_TOPICS || searchTopicCounts.containsKey(token)) {
                        searchTopicCounts.computeIfAbsent(token, k -> new LongAdder()).increment();
                    }
                });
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
        }

        List<CategoryDemandSignalResponse> signals = buckets.values().stream()
                .map(this::toSignalResponse)
                .sorted(Comparator.comparingLong(this::demandScore).reversed()
                        .thenComparing(CategoryDemandSignalResponse::categoryName))
                .limit(12)
                .toList();

        List<String> topTopics = searchTopicCounts.entrySet().stream()
                .sorted(Map.Entry.<String, LongAdder>comparingByValue(
                        Comparator.comparingLong(LongAdder::sum)).reversed())
                .limit(6)
                .map(e -> e.getKey() + " (" + e.getValue().sum() + " anonymized queries)")
                .toList();

        String markdown = buildSanitizedMarkdown(signals, topTopics);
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
        long score = (a.orderCount * 5L) + (a.cartCount * 3L) + (a.wishlistCount * 2L);
        String strength = score >= 10 ? "HIGH" : (score >= 3 ? "MEDIUM" : "EMERGING");

        String recommendation;
        if (a.lowStockProducts > 0 && score > 0) {
            recommendation = "Active buyer demand with low inventory — prioritize harvest restock and highlight freshness.";
        } else if (score > 0 && a.activeProducts == 0) {
            recommendation = "Unmet consumer interest with zero active listings — strong opportunity to list new produce.";
        } else if (FarmingType.ORGANIC.name().equals(a.farmingType) && score > 0) {
            recommendation = "Sustained organic buyer interest — feature organic certification and farm story in campaigns.";
        } else if (a.lowStockProducts > 0) {
            recommendation = "Low stock alert on active listings — replenish quantity to prevent missed orders.";
        } else {
            recommendation = "Steady catalog availability — use value bundles or seasonal promotions to grow conversion.";
        }

        return new CategoryDemandSignalResponse(
                a.categoryName,
                a.farmingType,
                a.orderCount,
                a.orderedQty,
                a.wishlistCount,
                a.cartCount,
                a.distinctConsumers,
                a.activeProducts,
                a.lowStockProducts,
                strength,
                recommendation
        );
    }

    private String buildSanitizedMarkdown(List<CategoryDemandSignalResponse> signals, List<String> topTopics) {
        StringBuilder sb = new StringBuilder();
        sb.append("# AgriConnect Approved Consumer Demand Brief (").append(LocalDate.now()).append(")\n\n");
        sb.append("Privacy Notice: Strictly aggregated at category and farming-type level. ")
                .append("Contains zero personal names, emails, phone numbers, addresses, or account IDs.\n\n");

        if (signals.isEmpty()) {
            sb.append("- No active marketplace order or product signals recorded yet.\n");
        } else {
            sb.append("## Category Demand & Supply Signals\n");
            for (CategoryDemandSignalResponse s : signals) {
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

        if (!topTopics.isEmpty()) {
            sb.append("\n## Anonymized Consumer Search Intent Keywords\n");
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
        long activeProducts;
        long lowStockProducts;

        MutableAggregate(String categoryName, String farmingType) {
            this.categoryName = categoryName;
            this.farmingType = farmingType;
        }
    }
}
