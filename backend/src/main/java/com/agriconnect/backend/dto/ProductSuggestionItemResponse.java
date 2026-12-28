package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductSuggestionItemResponse(
        UUID id,
        String name,
        String categoryName,
        String categorySlug,
        FarmingType farmingType,
        BigDecimal price,
        MeasurementUnit unit,
        StockStatus stockStatus,
        String primaryImageUrl,
        String matchType
) {
}
