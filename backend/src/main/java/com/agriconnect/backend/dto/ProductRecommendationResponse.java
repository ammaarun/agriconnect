package com.agriconnect.backend.dto;

public record ProductRecommendationResponse(
        PublicProductSummaryResponse product,
        String reason,
        String badge
) {
}
