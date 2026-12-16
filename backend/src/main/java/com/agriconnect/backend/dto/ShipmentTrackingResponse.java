package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmerOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ShipmentTrackingResponse(
        UUID farmerOrderId,
        UUID farmerId,
        String farmName,
        FarmerOrderStatus currentStatus,
        String statusReason,
        Instant deliveredAt,
        BigDecimal totalAmount,
        List<OrderItemResponse> items,
        List<OrderStatusHistoryResponse> timeline
) {
}
