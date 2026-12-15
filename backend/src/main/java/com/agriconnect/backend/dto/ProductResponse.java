package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        UUID farmerId,
        String farmName,
        String farmerName,
        UUID categoryId,
        String categoryName,
        String categorySlug,
        String name,
        String description,
        BigDecimal price,
        MeasurementUnit unit,
        BigDecimal availableQuantity,
        LocalDate harvestDate,
        LocalDate expiryDate,
        FarmingType farmingType,
        boolean organicVerified,
        String location,
        ApprovalStatus approvalStatus,
        String rejectionReason,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
