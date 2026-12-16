package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderTrackingResponse(
        UUID orderId,
        String orderNumber,
        OrderStatus orderStatus,
        PaymentMethod paymentMethod,
        BigDecimal totalAmount,
        ShippingAddressSnapshot shippingAddress,
        Instant placedAt,
        Instant cancelledAt,
        String cancellationReason,
        List<ShipmentTrackingResponse> shipments
) {
}
