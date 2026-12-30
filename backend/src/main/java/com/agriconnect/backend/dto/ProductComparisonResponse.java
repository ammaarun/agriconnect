package com.agriconnect.backend.dto;

import java.util.List;
import java.util.UUID;

public record ProductComparisonResponse(
        List<ProductComparisonItemResponse> items,
        UUID lowestPriceProductId,
        String comparisonNote
) {
}
