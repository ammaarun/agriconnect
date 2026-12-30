package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import org.springframework.data.domain.Page;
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

public interface FarmerOrderRepository extends JpaRepository<FarmerOrder, UUID> {

    interface FarmerOrderAnalyticsRow {
        UUID getFarmerOrderId();

        UUID getOrderId();

        FarmerOrderStatus getFarmerOrderStatus();

        OrderStatus getOrderStatus();

        BigDecimal getOrderTotalAmount();

        BigDecimal getFarmerOrderTotalAmount();

        Instant getCreatedAt();

        PaymentStatus getSuccessPaymentStatus();
    }

    @EntityGraph(attributePaths = {"order", "order.user", "farmer"})
    Page<FarmerOrder> findByFarmerId(UUID farmerId, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "farmer"})
    Page<FarmerOrder> findByFarmerIdAndStatus(UUID farmerId, FarmerOrderStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "farmer", "items", "items.product"})
    Optional<FarmerOrder> findWithDetailsById(UUID id);

    @EntityGraph(attributePaths = {"farmer", "items", "items.product"})
    List<FarmerOrder> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    List<FarmerOrder> findByOrderIdIn(Collection<UUID> orderIds);

    long countByFarmerId(UUID farmerId);

    long countByFarmerIdAndStatusIn(UUID farmerId, Collection<FarmerOrderStatus> statuses);

    @Query("SELECT COALESCE(SUM(fo.totalAmount), 0) FROM FarmerOrder fo WHERE fo.farmer.id = :farmerId AND fo.status IN :statuses")
    BigDecimal sumTotalAmountByFarmerIdAndStatusIn(@Param("farmerId") UUID farmerId,
                                                   @Param("statuses") Collection<FarmerOrderStatus> statuses);

    @Query("""
            SELECT fo.id AS farmerOrderId,
                   o.id AS orderId,
                   fo.status AS farmerOrderStatus,
                   o.status AS orderStatus,
                   o.totalAmount AS orderTotalAmount,
                   fo.totalAmount AS farmerOrderTotalAmount,
                   fo.createdAt AS createdAt,
                   pay.status AS successPaymentStatus
            FROM FarmerOrder fo
            JOIN fo.order o
            LEFT JOIN Payment pay ON pay.order.id = o.id AND pay.status = :successStatus
            WHERE fo.farmer.id = :farmerId
            ORDER BY fo.createdAt DESC
            """)
    List<FarmerOrderAnalyticsRow> findAnalyticsRowsByFarmerId(@Param("farmerId") UUID farmerId,
                                                              @Param("successStatus") PaymentStatus successStatus);
}
