package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.enums.FarmingType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    interface CartInterestRow {
        String getCategoryName();

        FarmingType getFarmingType();

        long getItemCount();

        long getDistinctConsumers();
    }

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    List<CartItem> findByCartIdOrderByCreatedAtAsc(UUID cartId);

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    Optional<CartItem> findByCartIdAndProductId(UUID cartId, UUID productId);

    void deleteByCartId(UUID cartId);

    long countByCartUserId(UUID userId);

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    List<CartItem> findByCartUserIdOrderByCreatedAtAsc(UUID userId);

    @Query("""
            SELECT DISTINCT c.name
            FROM CartItem ci
            JOIN ci.cart ct
            JOIN ci.product p
            JOIN p.category c
            WHERE ct.user.id = :userId
            """)
    List<String> findPreferredCategoryNamesByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT ci.product.id
            FROM CartItem ci
            JOIN ci.cart ct
            WHERE ct.user.id = :userId
            """)
    List<UUID> findProductIdsByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT c.name AS categoryName,
                   p.farmingType AS farmingType,
                   COUNT(ci.id) AS itemCount,
                   COUNT(DISTINCT ct.user.id) AS distinctConsumers
            FROM CartItem ci
            JOIN ci.cart ct
            JOIN ci.product p
            JOIN p.category c
            GROUP BY c.name, p.farmingType
            """)
    List<CartInterestRow> summarizeCartByCategoryAndFarmingType();
}
