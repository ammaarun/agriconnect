package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ConsumerCategoryAffinityResponse;
import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.ConsumerDashboardResponse;
import com.agriconnect.backend.dto.ConsumerFrequentProductResponse;
import com.agriconnect.backend.dto.ConsumerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.ConsumerIntelligenceService;
import com.agriconnect.backend.service.DashboardService;
import com.agriconnect.backend.service.ProductIntelligenceService;
import com.agriconnect.backend.service.UserContextService;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ConsumerIntelligenceServiceImpl implements ConsumerIntelligenceService {

    private static final int MAX_CATEGORIES = 6;
    private static final int MAX_FREQUENT_PRODUCTS = 6;
    private static final int MAX_RECOMMENDATIONS = 4;
    private static final Set<FarmerOrderStatus> EXCLUDED_FARMER_ORDER_STATUSES =
            Set.of(FarmerOrderStatus.CANCELLED, FarmerOrderStatus.REJECTED);

    private final DashboardService dashboardService;
    private final OrderItemRepository orderItemRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final PublicProductMapper publicProductMapper;
    private final ProductIntelligenceService productIntelligenceService;
    private final UserContextService userContextService;

    public ConsumerIntelligenceServiceImpl(
            DashboardService dashboardService,
            OrderItemRepository orderItemRepository,
            CartItemRepository cartItemRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            PublicProductMapper publicProductMapper,
            ProductIntelligenceService productIntelligenceService,
            UserContextService userContextService) {
        this.dashboardService = dashboardService;
        this.orderItemRepository = orderItemRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.publicProductMapper = publicProductMapper;
        this.productIntelligenceService = productIntelligenceService;
        this.userContextService = userContextService;
    }

    @Override
    @Transactional
    public ConsumerIntelligenceOverviewResponse getOverview(UUID consumerUserId) {
        ConsumerDashboardResponse dashboard = dashboardService.getConsumerDashboard(consumerUserId);

        List<ConsumerCategoryAffinityResponse> frequentCategories = orderItemRepository
                .findConsumerCategoryPurchases(consumerUserId, OrderStatus.CANCELLED, EXCLUDED_FARMER_ORDER_STATUSES)
                .stream()
                .limit(MAX_CATEGORIES)
                .map(row -> new ConsumerCategoryAffinityResponse(
                        row.getCategoryId(),
                        row.getCategoryName(),
                        row.getCategorySlug(),
                        row.getOrderCount(),
                        row.getTotalQuantity(),
                        row.getTotalSpent()))
                .toList();

        List<OrderItemRepository.ConsumerProductFrequencyRow> frequentRows = orderItemRepository
                .findConsumerFrequentProducts(
                        consumerUserId,
                        OrderStatus.CANCELLED,
                        EXCLUDED_FARMER_ORDER_STATUSES,
                        PageRequest.of(0, MAX_FREQUENT_PRODUCTS));

        List<ConsumerFrequentProductResponse> frequentProducts = buildFrequentProducts(frequentRows);
        Set<UUID> frequentProductIds = frequentProducts.stream()
                .map(ConsumerFrequentProductResponse::productId)
                .collect(java.util.stream.Collectors.toSet());

        List<ProductRecommendationResponse> recommendations = selectDistinctRecommendations(
                productIntelligenceService.getConsumerRecommendations(consumerUserId, 8),
                frequentProductIds);

        ConsumerContextResponse consumerContext = userContextService != null
                ? userContextService.getConsumerContext(consumerUserId)
                : null;
        List<String> savedPreferencesSummary = buildSavedPreferenceSummary(consumerContext, frequentCategories);

        boolean hasShoppingHistory = dashboard.totalOrders() > 0
                || dashboard.cartItemCount() > 0
                || dashboard.wishlistItemCount() > 0
                || (consumerContext != null && consumerContext.hasSavedContext());

        String activitySummary = buildActivitySummary(dashboard, frequentCategories);
        String emptyStateMessage = hasShoppingHistory
                ? null
                : "No orders or saved preferences yet. Browse fresh produce, save favorites, or ask the Shopping Assistant to personalize your marketplace.";

        return new ConsumerIntelligenceOverviewResponse(
                dashboard.totalOrders(),
                dashboard.activeOrders(),
                dashboard.completedOrders(),
                dashboard.cancelledOrders(),
                dashboard.totalSpent(),
                dashboard.cartItemCount(),
                dashboard.wishlistItemCount(),
                dashboard.savedAddressCount(),
                dashboard.recentOrders(),
                frequentCategories,
                frequentProducts,
                recommendations,
                savedPreferencesSummary,
                activitySummary,
                hasShoppingHistory,
                emptyStateMessage);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductRecommendationResponse> getSmartCartSuggestions(UUID consumerUserId, int limit) {
        int safeLimit = limit <= 0 ? 4 : Math.min(limit, 8);
        List<CartItem> cartItems = cartItemRepository.findByCartUserIdOrderByCreatedAtAsc(consumerUserId);
        Set<UUID> cartProductIds = new LinkedHashSet<>();
        for (CartItem item : cartItems) {
            cartProductIds.add(item.getProduct().getId());
        }

        List<ProductRecommendationResponse> suggestions = new ArrayList<>();
        Set<UUID> seen = new LinkedHashSet<>();

        for (CartItem item : cartItems) {
            Product product = item.getProduct();
            boolean outOrLow = !ProductPolicy.isPubliclyAvailable(product)
                    || product.getAvailableQuantity() == null
                    || product.getAvailableQuantity().compareTo(BigDecimal.ZERO) <= 0
                    || item.getQuantity().compareTo(product.getAvailableQuantity()) > 0;
            if (outOrLow && ProductPolicy.isPubliclyAvailable(product)) {
                for (ProductRecommendationResponse alt : productIntelligenceService.getProductAlternatives(product.getId(), 2)) {
                    UUID altId = alt.product().id();
                    if (!cartProductIds.contains(altId) && seen.add(altId)) {
                        suggestions.add(new ProductRecommendationResponse(
                                alt.product(),
                                "In-stock replacement option for " + product.getName(),
                                "Replacement"));
                        if (suggestions.size() >= safeLimit) {
                            return suggestions;
                        }
                    }
                }
            }
        }

        List<ProductRecommendationResponse> personal = productIntelligenceService.getConsumerRecommendations(consumerUserId, 8);
        for (ProductRecommendationResponse rec : personal) {
            if (rec != null && rec.product() != null) {
                UUID recId = rec.product().id();
                if (!cartProductIds.contains(recId) && seen.add(recId)) {
                    suggestions.add(rec);
                    if (suggestions.size() >= safeLimit) {
                        break;
                    }
                }
            }
        }
        return suggestions;
    }

    private List<ConsumerFrequentProductResponse> buildFrequentProducts(
            List<OrderItemRepository.ConsumerProductFrequencyRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = rows.stream()
                .map(OrderItemRepository.ConsumerProductFrequencyRow::getProductId)
                .toList();
        Map<UUID, Product> productsById = new LinkedHashMap<>();
        productRepository.findAllById(ids).forEach(product -> productsById.put(product.getId(), product));

        List<UUID> visibleIds = productsById.values().stream()
                .filter(ProductPolicy::isPubliclyAvailable)
                .map(Product::getId)
                .toList();
        Map<UUID, String> primaryImages = ProductPolicy.loadPrimaryImageUrls(productImageRepository, visibleIds);

        List<ConsumerFrequentProductResponse> result = new ArrayList<>();
        for (OrderItemRepository.ConsumerProductFrequencyRow row : rows) {
            Product product = productsById.get(row.getProductId());
            PublicProductSummaryResponse summary = null;
            boolean availableNow = false;
            if (product != null && ProductPolicy.isPubliclyAvailable(product)) {
                summary = publicProductMapper.toSummary(product, primaryImages.get(product.getId()));
                availableNow = product.getAvailableQuantity() != null
                        && product.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0;
            }
            result.add(new ConsumerFrequentProductResponse(
                    row.getProductId(),
                    row.getProductName(),
                    row.getCategoryName(),
                    row.getUnit(),
                    row.getOrderCount(),
                    row.getTotalQuantity(),
                    row.getTotalSpent(),
                    row.getLastOrderedAt(),
                    availableNow,
                    summary));
        }
        return result;
    }

    private List<ProductRecommendationResponse> selectDistinctRecommendations(
            List<ProductRecommendationResponse> candidates,
            Set<UUID> frequentProductIds) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<ProductRecommendationResponse> selected = new ArrayList<>();
        Set<UUID> seen = new LinkedHashSet<>();

        for (ProductRecommendationResponse rec : candidates) {
            if (rec == null || rec.product() == null) {
                continue;
            }
            UUID id = rec.product().id();
            if (!frequentProductIds.contains(id) && seen.add(id)) {
                selected.add(rec);
                if (selected.size() >= MAX_RECOMMENDATIONS) {
                    return selected;
                }
            }
        }
        for (ProductRecommendationResponse rec : candidates) {
            if (rec == null || rec.product() == null) {
                continue;
            }
            if (seen.add(rec.product().id())) {
                selected.add(rec);
                if (selected.size() >= MAX_RECOMMENDATIONS) {
                    break;
                }
            }
        }
        return selected;
    }

    private List<String> buildSavedPreferenceSummary(
            ConsumerContextResponse context,
            List<ConsumerCategoryAffinityResponse> frequentCategories) {
        List<String> summary = new ArrayList<>();
        if (context != null && context.hasSavedContext()) {
            if (context.farmingPreference() != null && !"ANY".equals(context.farmingPreference())) {
                summary.add("Farming preference: " + context.farmingPreference());
            }
            if (context.budgetBand() != null && !"STANDARD".equals(context.budgetBand())) {
                summary.add("Budget focus: " + context.budgetBand());
            }
            if (context.preferredCategories() != null && !context.preferredCategories().isEmpty()) {
                summary.add("Preferred categories: " + String.join(", ", context.preferredCategories()));
            }
            if (context.preferredUnits() != null && !context.preferredUnits().isEmpty()) {
                summary.add("Preferred units: " + String.join(", ", context.preferredUnits()));
            }
            if (context.qualityTags() != null && !context.qualityTags().isEmpty()) {
                summary.add("Quality focus: " + String.join(", ", context.qualityTags()));
            }
        }
        if (summary.isEmpty() && !frequentCategories.isEmpty()) {
            summary.add("Top purchased category: " + frequentCategories.getFirst().categoryName());
        }
        return summary;
    }

    private String buildActivitySummary(
            ConsumerDashboardResponse dashboard,
            List<ConsumerCategoryAffinityResponse> frequentCategories) {
        if (dashboard.totalOrders() == 0) {
            if (dashboard.cartItemCount() > 0 || dashboard.wishlistItemCount() > 0) {
                return String.format(
                        "You have %d item(s) in your cart and %d saved in your wishlist, with no placed orders yet.",
                        dashboard.cartItemCount(), dashboard.wishlistItemCount());
            }
            return "Ready to discover fresh produce from verified local farms.";
        }
        String topCategory = frequentCategories.isEmpty()
                ? "mixed farm categories"
                : frequentCategories.getFirst().categoryName();
        return String.format(
                "%d non-cancelled/total order(s) (%d active, %d completed), INR %s spent, top category: %s.",
                dashboard.totalOrders(),
                dashboard.activeOrders(),
                dashboard.completedOrders(),
                dashboard.totalSpent().toPlainString(),
                topCategory);
    }
}
