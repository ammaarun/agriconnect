package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.StockStatus;

import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
        UUID id,
        UUID productId,
        String productName,
        MeasurementUnit unit,
        BigDecimal unitPrice,
        BigDecimal quantity,
        BigDecimal lineTotal,
        BigDecimal availableQuantity,
        StockStatus stockStatus,
        boolean availableForPurchase,
        String primaryImageUrl,
        UUID farmerId,
        String farmName
) {
}
