package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.OrderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    interface DemandCategoryRow {
        String getCategoryName();

        FarmingType getFarmingType();

        long getOrderCount();

        BigDecimal getTotalQuantity();

        long getDistinctConsumers();
    }

    @EntityGraph(attributePaths = {"farmerOrder", "farmerOrder.order", "farmerOrder.order.user", "product"})
    Optional<OrderItem> findWithOrderById(UUID id);

    @Query("""
            SELECT c.name AS categoryName,
                   p.farmingType AS farmingType,
                   COUNT(DISTINCT o.id) AS orderCount,
                   COALESCE(SUM(oi.quantity), 0) AS totalQuantity,
                   COUNT(DISTINCT o.user.id) AS distinctConsumers
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            JOIN p.category c
            WHERE o.status <> :excludedStatus
            GROUP BY c.name, p.farmingType
            """)
    List<DemandCategoryRow> summarizeDemandByCategoryAndFarmingType(@Param("excludedStatus") OrderStatus excludedStatus);

    @Query("""
            SELECT DISTINCT c.name
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            JOIN p.category c
            WHERE o.user.id = :userId
              AND o.status <> :excludedStatus
            """)
    List<String> findOrderedCategoryNamesByUserId(@Param("userId") UUID userId,
                                                  @Param("excludedStatus") OrderStatus excludedStatus);
}
