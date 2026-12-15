package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.PaymentMethod;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CheckoutPreviewRequest(

        @NotNull(message = "Delivery address ID is required")
        UUID addressId,

        @NotNull(message = "Payment method is required")
        PaymentMethod paymentMethod
) {
}
