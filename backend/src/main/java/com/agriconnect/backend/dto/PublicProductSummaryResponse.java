package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PublicProductSummaryResponse(
        UUID id,
        String name,
        BigDecimal price,
        MeasurementUnit unit,
        BigDecimal availableQuantity,
        StockStatus stockStatus,
        FarmingType farmingType,
        boolean organicVerified,
        String location,
        String primaryImageUrl,
        UUID categoryId,
        String categoryName,
        String categorySlug,
        UUID farmerId,
        String farmName,
        String farmerCity,
        String farmerState,
        Instant createdAt
) {
}
