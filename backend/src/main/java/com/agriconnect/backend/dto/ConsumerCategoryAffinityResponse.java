package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ConsumerCategoryAffinityResponse(
        UUID categoryId,
        String categoryName,
        String categorySlug,
        long orderCount,
        BigDecimal totalQuantity,
        BigDecimal totalSpent
) {
}
