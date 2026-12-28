package com.agriconnect.backend.dto;

import java.util.List;

public record TrendingDiscoveryResponse(
        boolean popularitySignalsActive,
        List<ProductRecommendationResponse> products
) {
}
