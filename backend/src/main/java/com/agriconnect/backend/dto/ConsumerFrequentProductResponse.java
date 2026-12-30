package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ConsumerFrequentProductResponse(
        UUID productId,
        String productName,
        String categoryName,
        MeasurementUnit unit,
        long orderCount,
        BigDecimal totalQuantity,
        BigDecimal totalSpent,
        Instant lastOrderedAt,
        boolean availableNow,
        PublicProductSummaryResponse product
) {
}
