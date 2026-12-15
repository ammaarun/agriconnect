package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateCodPaymentRequest(

        @NotNull(message = "Order ID is required")
        UUID orderId
) {
}
