package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        String orderNumber,
        OrderStatus status,
        PaymentMethod paymentMethod,
        BigDecimal subtotal,
        BigDecimal deliveryCharge,
        BigDecimal totalAmount,
        ShippingAddressSnapshot shippingAddress,
        List<FarmerOrderResponse> farmerOrders,
        String idempotencyKey,
        String cancellationReason,
        Instant cancelledAt,
        Instant createdAt,
        Instant updatedAt
) {
}
