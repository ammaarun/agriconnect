package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record ConsumerIntelligenceOverviewResponse(
        long totalOrders,
        long activeOrders,
        long completedOrders,
        long cancelledOrders,
        BigDecimal totalSpent,
        long cartItemCount,
        long wishlistItemCount,
        long savedAddressCount,
        List<OrderSummaryResponse> recentOrders,
        List<ConsumerCategoryAffinityResponse> frequentCategories,
        List<ConsumerFrequentProductResponse> frequentProducts,
        List<ProductRecommendationResponse> recommendations,
        List<String> savedPreferencesSummary,
        String activitySummary,
        boolean hasShoppingHistory,
        String emptyStateMessage
) {
}
