package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.InventoryTransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InventoryTransactionResponse(
        UUID id,
        UUID productId,
        InventoryTransactionType type,
        BigDecimal quantityChange,
        BigDecimal quantityAfter,
        String note,
        String createdByName,
        Instant createdAt
) {
}
