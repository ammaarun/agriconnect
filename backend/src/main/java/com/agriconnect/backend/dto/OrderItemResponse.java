package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponse(
        UUID id,
        UUID productId,
        String productName,
        MeasurementUnit unit,
        BigDecimal unitPrice,
        BigDecimal quantity,
        BigDecimal lineTotal
) {
}
