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
        long distinctFarmerSignals,
        long activeProductCount,
        long lowStockProductCount,
        String demandStrength,
        String recommendation,
        boolean privacySuppressed
) {
    public CategoryDemandSignalResponse(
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
            String recommendation) {
        this(categoryName, farmingType, orderCount, orderedQuantity, wishlistCount, cartCount,
                distinctConsumerSignals, 0L, activeProductCount, lowStockProductCount,
                demandStrength, recommendation, false);
    }
}
