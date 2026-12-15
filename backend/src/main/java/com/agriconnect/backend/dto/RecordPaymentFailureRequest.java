package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record RecordPaymentFailureRequest(

        @NotNull(message = "Order ID is required")
        UUID orderId,

        @NotBlank(message = "Razorpay order ID is required")
        String razorpayOrderId,

        @NotBlank(message = "Failure reason is required")
        @Size(max = 500, message = "Failure reason must be at most 500 characters")
        String failureReason
) {
}
