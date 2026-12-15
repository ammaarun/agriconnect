package com.agriconnect.backend.enums;

import java.math.BigDecimal;

public enum StockStatus {
    IN_STOCK,
    LOW_STOCK,
    OUT_OF_STOCK;

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("5");

    public static StockStatus fromQuantity(BigDecimal availableQuantity) {
        if (availableQuantity == null || availableQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            return OUT_OF_STOCK;
        }
        if (availableQuantity.compareTo(LOW_STOCK_THRESHOLD) <= 0) {
            return LOW_STOCK;
        }
        return IN_STOCK;
    }
}
