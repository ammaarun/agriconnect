package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ProductComparisonItemResponse(
        UUID id,
        String name,
        String categoryName,
        String categorySlug,
        String description,
        BigDecimal price,
        MeasurementUnit unit,
        String pricePerUnitLabel,
        String normalizedRateLabel,
        BigDecimal availableQuantity,
        StockStatus stockStatus,
        FarmingType farmingType,
        boolean organicVerified,
        String farmName,
        String farmerCity,
        String farmerState,
        String location,
        String primaryImageUrl,
        LocalDate harvestDate,
        LocalDate expiryDate
) {
}
