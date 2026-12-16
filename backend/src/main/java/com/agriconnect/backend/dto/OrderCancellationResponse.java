package com.agriconnect.backend.dto;

public record OrderCancellationResponse(
        OrderResponse order,
        RefundResponse refund
) {
}
