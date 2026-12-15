package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.InventoryTransactionType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AdjustStockRequest(

        @NotNull(message = "Transaction type is required")
        InventoryTransactionType type,

        @NotNull(message = "Quantity change is required")
        @Digits(integer = 8, fraction = 2, message = "Quantity change must have at most 8 integer digits and 2 decimals")
        BigDecimal quantityChange,

        @Size(max = 500, message = "Note must be at most 500 characters")
        String note
) {
}
