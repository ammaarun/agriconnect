package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmerOrderStatus;

import java.time.Instant;
import java.util.UUID;

public record OrderStatusHistoryResponse(
        UUID id,
        FarmerOrderStatus status,
        String changedByName,
        String note,
        Instant createdAt
) {
}
