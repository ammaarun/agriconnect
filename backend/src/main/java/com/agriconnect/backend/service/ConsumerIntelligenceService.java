package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ConsumerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;

import java.util.List;
import java.util.UUID;

public interface ConsumerIntelligenceService {

    ConsumerIntelligenceOverviewResponse getOverview(UUID consumerUserId);

    List<ProductRecommendationResponse> getSmartCartSuggestions(UUID consumerUserId, int limit);
}
