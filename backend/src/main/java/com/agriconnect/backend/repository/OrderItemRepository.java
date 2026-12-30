package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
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

    interface FarmerProductPerformanceRow {
        UUID getProductId();

        String getProductName();

        MeasurementUnit getUnit();

        BigDecimal getAvailableQuantity();

        ApprovalStatus getApprovalStatus();

        long getOrderCount();

        BigDecimal getUnitsSold();

        BigDecimal getVerifiedPaidRevenue();

        BigDecimal getTotalBookedRevenue();
    }

    interface FarmerOrderUnitsRow {
        UUID getFarmerOrderId();

        BigDecimal getUnitsSold();
    }

    interface ProductDemandWindowRow {
        UUID getProductId();

        long getOrderCount();

        BigDecimal getUnitsSold();

        Instant getLastOrderAt();
    }

    interface ConsumerCategoryPurchaseRow {
        UUID getCategoryId();

        String getCategoryName();

        String getCategorySlug();

        long getOrderCount();

        BigDecimal getTotalQuantity();

        BigDecimal getTotalSpent();
    }

    interface ConsumerProductFrequencyRow {
        UUID getProductId();

        String getProductName();

        String getCategoryName();

        MeasurementUnit getUnit();

        long getOrderCount();

        BigDecimal getTotalQuantity();

        BigDecimal getTotalSpent();

        Instant getLastOrderedAt();
    }

    interface ProductSalesWindowRow {
        UUID getProductId();

        String getProductName();

        String getCategoryName();

        MeasurementUnit getUnit();

        ApprovalStatus getApprovalStatus();

        BigDecimal getAvailableQuantity();

        long getQualifyingOrderCount();

        long getCancelledOrRejectedCount();

        BigDecimal getUnitsSold();

        BigDecimal getVerifiedPaidRevenue();

        BigDecimal getPendingSettlementRevenue();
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

    @Query("""
            SELECT p.id AS productId,
                   p.name AS productName,
                   p.unit AS unit,
                   p.availableQuantity AS availableQuantity,
                   p.approvalStatus AS approvalStatus,
                   COUNT(DISTINCT fo.id) AS orderCount,
                   COALESCE(SUM(oi.quantity), 0) AS unitsSold,
                   COALESCE(SUM(CASE WHEN pay.status = :successStatus THEN oi.lineTotal ELSE :zeroAmount END), 0) AS verifiedPaidRevenue,
                   COALESCE(SUM(oi.lineTotal), 0) AS totalBookedRevenue
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            LEFT JOIN Payment pay ON pay.order.id = o.id AND pay.status = :successStatus
            WHERE fo.farmer.id = :farmerId
              AND o.status <> :excludedOrderStatus
              AND fo.status NOT IN :excludedFarmerOrderStatuses
            GROUP BY p.id, p.name, p.unit, p.availableQuantity, p.approvalStatus
            ORDER BY COALESCE(SUM(CASE WHEN pay.status = :successStatus THEN oi.lineTotal ELSE :zeroAmount END), 0) DESC,
                     COALESCE(SUM(oi.quantity), 0) DESC,
                     p.name ASC
            """)
    List<FarmerProductPerformanceRow> findBestPerformingProductsByFarmerId(
            @Param("farmerId") UUID farmerId,
            @Param("successStatus") PaymentStatus successStatus,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses,
            @Param("zeroAmount") BigDecimal zeroAmount,
            Pageable pageable);

    @Query("""
            SELECT fo.id AS farmerOrderId,
                   COALESCE(SUM(oi.quantity), 0) AS unitsSold
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            WHERE fo.farmer.id = :farmerId
              AND fo.createdAt >= :since
              AND o.status <> :excludedOrderStatus
              AND fo.status NOT IN :excludedFarmerOrderStatuses
            GROUP BY fo.id
            """)
    List<FarmerOrderUnitsRow> sumUnitsByFarmerOrderSince(
            @Param("farmerId") UUID farmerId,
            @Param("since") Instant since,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses);

    @Query("""
            SELECT oi.product.id AS productId,
                   COUNT(DISTINCT fo.id) AS orderCount,
                   COALESCE(SUM(oi.quantity), 0) AS unitsSold,
                   MAX(fo.createdAt) AS lastOrderAt
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            WHERE fo.farmer.id = :farmerId
              AND fo.createdAt >= :since
              AND o.status <> :excludedOrderStatus
              AND fo.status NOT IN :excludedFarmerOrderStatuses
            GROUP BY oi.product.id
            """)
    List<ProductDemandWindowRow> summarizeProductDemandSince(
            @Param("farmerId") UUID farmerId,
            @Param("since") Instant since,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses);

    @Query("""
            SELECT p.id AS productId,
                   p.name AS productName,
                   c.name AS categoryName,
                   p.unit AS unit,
                   p.approvalStatus AS approvalStatus,
                   p.availableQuantity AS availableQuantity,
                   COUNT(DISTINCT CASE WHEN o.status <> :excludedOrderStatus AND fo.status NOT IN :excludedFarmerOrderStatuses THEN fo.id ELSE NULL END) AS qualifyingOrderCount,
                   COUNT(DISTINCT CASE WHEN o.status = :excludedOrderStatus OR fo.status IN :excludedFarmerOrderStatuses THEN fo.id ELSE NULL END) AS cancelledOrRejectedCount,
                   COALESCE(SUM(CASE WHEN o.status <> :excludedOrderStatus AND fo.status NOT IN :excludedFarmerOrderStatuses THEN oi.quantity ELSE :zeroAmount END), 0) AS unitsSold,
                   COALESCE(SUM(CASE WHEN o.status <> :excludedOrderStatus AND fo.status NOT IN :excludedFarmerOrderStatuses AND pay.status = :successStatus THEN oi.lineTotal ELSE :zeroAmount END), 0) AS verifiedPaidRevenue,
                   COALESCE(SUM(CASE WHEN o.status <> :excludedOrderStatus AND fo.status NOT IN :excludedFarmerOrderStatuses AND pay.status IS NULL AND NOT EXISTS (SELECT 1 FROM Payment pf WHERE pf.order.id = o.id AND pf.status = :failedStatus) THEN oi.lineTotal ELSE :zeroAmount END), 0) AS pendingSettlementRevenue
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            JOIN p.category c
            LEFT JOIN Payment pay ON pay.order.id = o.id AND pay.status = :successStatus
            WHERE fo.farmer.id = :farmerId
              AND fo.createdAt >= :since
            GROUP BY p.id, p.name, c.name, p.unit, p.approvalStatus, p.availableQuantity
            """)
    List<ProductSalesWindowRow> summarizeProductSalesInWindow(
            @Param("farmerId") UUID farmerId,
            @Param("since") Instant since,
            @Param("successStatus") PaymentStatus successStatus,
            @Param("failedStatus") PaymentStatus failedStatus,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses,
            @Param("zeroAmount") BigDecimal zeroAmount);

    @Query("""
            SELECT c.id AS categoryId,
                   c.name AS categoryName,
                   c.slug AS categorySlug,
                   COUNT(DISTINCT o.id) AS orderCount,
                   COALESCE(SUM(oi.quantity), 0) AS totalQuantity,
                   COALESCE(SUM(oi.lineTotal), 0) AS totalSpent
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            JOIN p.category c
            WHERE o.user.id = :userId
              AND o.status <> :excludedOrderStatus
              AND fo.status NOT IN :excludedFarmerOrderStatuses
            GROUP BY c.id, c.name, c.slug
            ORDER BY COUNT(DISTINCT o.id) DESC, COALESCE(SUM(oi.lineTotal), 0) DESC, c.name ASC
            """)
    List<ConsumerCategoryPurchaseRow> findConsumerCategoryPurchases(
            @Param("userId") UUID userId,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses);

    @Query("""
            SELECT p.id AS productId,
                   p.name AS productName,
                   c.name AS categoryName,
                   p.unit AS unit,
                   COUNT(DISTINCT o.id) AS orderCount,
                   COALESCE(SUM(oi.quantity), 0) AS totalQuantity,
                   COALESCE(SUM(oi.lineTotal), 0) AS totalSpent,
                   MAX(o.createdAt) AS lastOrderedAt
            FROM OrderItem oi
            JOIN oi.farmerOrder fo
            JOIN fo.order o
            JOIN oi.product p
            JOIN p.category c
            WHERE o.user.id = :userId
              AND o.status <> :excludedOrderStatus
              AND fo.status NOT IN :excludedFarmerOrderStatuses
            GROUP BY p.id, p.name, c.name, p.unit
            ORDER BY COUNT(DISTINCT o.id) DESC, MAX(o.createdAt) DESC, p.name ASC
            """)
    List<ConsumerProductFrequencyRow> findConsumerFrequentProducts(
            @Param("userId") UUID userId,
            @Param("excludedOrderStatus") OrderStatus excludedOrderStatus,
            @Param("excludedFarmerOrderStatuses") Collection<FarmerOrderStatus> excludedFarmerOrderStatuses,
            Pageable pageable);
}
