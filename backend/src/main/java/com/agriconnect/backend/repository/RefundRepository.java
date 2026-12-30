package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.enums.RefundStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    interface FarmerRefundRow {
        UUID getOrderId();

        UUID getFarmerOrderId();

        BigDecimal getAmount();
    }

    @EntityGraph(attributePaths = {"payment", "farmerOrder"})
    List<Refund> findByPaymentIdOrderByCreatedAtDesc(UUID paymentId);

    List<Refund> findByPaymentIdAndStatusIn(UUID paymentId, List<RefundStatus> statuses);

    @Query("SELECT COALESCE(SUM(r.amount), 0) FROM Refund r WHERE r.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") RefundStatus status);

    @Query("""
            SELECT p.order.id AS orderId,
                   fo.id AS farmerOrderId,
                   r.amount AS amount
            FROM Refund r
            JOIN r.payment p
            LEFT JOIN r.farmerOrder fo
            WHERE r.status IN :statuses
              AND (
                  (fo IS NOT NULL AND fo.farmer.id = :farmerId)
                  OR (fo IS NULL AND EXISTS (
                      SELECT 1 FROM FarmerOrder f2
                      WHERE f2.order.id = p.order.id AND f2.farmer.id = :farmerId
                  ))
              )
            """)
    List<FarmerRefundRow> findRefundRowsForFarmer(@Param("farmerId") UUID farmerId,
                                                  @Param("statuses") List<RefundStatus> statuses);
}
