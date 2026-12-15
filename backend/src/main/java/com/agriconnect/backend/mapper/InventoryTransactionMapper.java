package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.InventoryTransactionResponse;
import com.agriconnect.backend.entity.InventoryTransaction;
import org.springframework.stereotype.Component;

@Component
public class InventoryTransactionMapper {

    public InventoryTransactionResponse toResponse(InventoryTransaction tx) {
        String createdByName = (tx.getCreatedBy() != null) ? tx.getCreatedBy().getFullName() : null;
        return new InventoryTransactionResponse(
                tx.getId(),
                tx.getProduct().getId(),
                tx.getType(),
                tx.getQuantityChange(),
                tx.getQuantityAfter(),
                tx.getNote(),
                createdByName,
                tx.getCreatedAt());
    }
}
