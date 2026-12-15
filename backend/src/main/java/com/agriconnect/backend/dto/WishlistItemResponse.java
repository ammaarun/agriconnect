package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WishlistItemResponse(
        UUID id,
        UUID productId,
        String productName,
        BigDecimal price,
        MeasurementUnit unit,
        StockStatus stockStatus,
        boolean availableForPurchase,
        String primaryImageUrl,
        UUID farmerId,
        String farmName,
        Instant addedAt
) {
}
