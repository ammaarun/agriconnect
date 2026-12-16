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

    @EntityGraph(attributePaths = {"payment", "farmerOrder"})
    List<Refund> findByPaymentIdOrderByCreatedAtDesc(UUID paymentId);

    List<Refund> findByPaymentIdAndStatusIn(UUID paymentId, List<RefundStatus> statuses);

    @Query("SELECT COALESCE(SUM(r.amount), 0) FROM Refund r WHERE r.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") RefundStatus status);
}
