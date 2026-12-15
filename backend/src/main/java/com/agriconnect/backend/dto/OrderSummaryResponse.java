package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderSummaryResponse(
        UUID id,
        String orderNumber,
        OrderStatus status,
        PaymentMethod paymentMethod,
        BigDecimal subtotal,
        BigDecimal deliveryCharge,
        BigDecimal totalAmount,
        int shipmentCount,
        Instant createdAt
) {
}
