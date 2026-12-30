package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.ProductComparisonResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.dto.ProductSearchSuggestionsResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.dto.TrendingDiscoveryResponse;

import java.util.List;
import java.util.UUID;

public interface ProductIntelligenceService {

    ProductSearchSuggestionsResponse getSearchSuggestions(String query, int limit);

    List<ProductRecommendationResponse> getRelatedProducts(UUID productId, int limit);

    List<ProductRecommendationResponse> getProductAlternatives(UUID productId, int limit);

    ProductComparisonResponse compareProducts(List<UUID> productIds);

    TrendingDiscoveryResponse getTrendingProducts(int limit);

    List<ProductRecommendationResponse> getConsumerRecommendations(UUID consumerUserId, int limit);

    List<PublicProductSummaryResponse> recommendForAssistant(
            UUID consumerUserId,
            String prompt,
            List<String> contextTexts,
            ConsumerContextResponse structuredContext,
            int limit);
}
