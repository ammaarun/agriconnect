package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.RefundStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID id,
        UUID paymentId,
        UUID farmerOrderId,
        BigDecimal amount,
        String reason,
        RefundStatus status,
        String razorpayRefundId,
        Instant processedAt,
        Instant createdAt
) {
}
