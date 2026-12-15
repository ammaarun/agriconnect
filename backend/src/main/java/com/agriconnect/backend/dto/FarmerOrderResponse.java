package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmerOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FarmerOrderResponse(
        UUID id,
        UUID orderId,
        String orderNumber,
        UUID farmerId,
        String farmName,
        String customerName,
        FarmerOrderStatus status,
        BigDecimal subtotal,
        BigDecimal deliveryCharge,
        BigDecimal totalAmount,
        String statusReason,
        Instant deliveredAt,
        ShippingAddressSnapshot shippingAddress,
        List<OrderItemResponse> items,
        List<OrderStatusHistoryResponse> statusHistory,
        Instant createdAt,
        Instant updatedAt
) {
}
