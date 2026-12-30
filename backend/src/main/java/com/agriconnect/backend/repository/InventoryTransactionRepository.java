package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.enums.InventoryTransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, UUID> {

    interface FarmerInventoryTxRow {
        UUID getProductId();

        InventoryTransactionType getType();

        BigDecimal getQuantityChange();

        Instant getCreatedAt();
    }

    @EntityGraph(attributePaths = "createdBy")
    Page<InventoryTransaction> findByProductIdOrderByCreatedAtDesc(UUID productId, Pageable pageable);

    @Query("""
            SELECT t.product.id AS productId,
                   t.type AS type,
                   t.quantityChange AS quantityChange,
                   t.createdAt AS createdAt
            FROM InventoryTransaction t
            WHERE t.product.farmer.id = :farmerId
              AND t.createdAt >= :since
            ORDER BY t.createdAt DESC
            """)
    List<FarmerInventoryTxRow> findFarmerTransactionsSince(@Param("farmerId") UUID farmerId,
                                                           @Param("since") Instant since);
}
