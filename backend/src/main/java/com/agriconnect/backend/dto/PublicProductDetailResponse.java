package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PublicProductDetailResponse(
        UUID id,
        String name,
        String description,
        BigDecimal price,
        MeasurementUnit unit,
        BigDecimal availableQuantity,
        StockStatus stockStatus,
        LocalDate harvestDate,
        LocalDate expiryDate,
        FarmingType farmingType,
        boolean organicVerified,
        String location,
        PublicCategoryInfo category,
        PublicFarmerInfo farmer,
        List<ProductImageResponse> images,
        Instant createdAt
) {
}
