package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        UUID orderId,
        String orderNumber,
        PaymentMethod paymentMethod,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String razorpayOrderId,
        String razorpayPaymentId,
        String razorpayKeyId,
        String failureReason,
        Instant paidAt,
        Instant createdAt
) {
}
