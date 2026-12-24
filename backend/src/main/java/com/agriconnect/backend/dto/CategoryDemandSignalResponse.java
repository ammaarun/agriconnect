package com.agriconnect.backend.dto;

import java.math.BigDecimal;

public record CategoryDemandSignalResponse(
        String categoryName,
        String farmingType,
        long orderCount,
        BigDecimal orderedQuantity,
        long wishlistCount,
        long cartCount,
        long distinctConsumerSignals,
        long activeProductCount,
        long lowStockProductCount,
        String demandStrength,
        String recommendation
) {
}
