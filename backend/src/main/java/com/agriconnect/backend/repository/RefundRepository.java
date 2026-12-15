package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.enums.RefundStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    @EntityGraph(attributePaths = {"payment", "farmerOrder"})
    List<Refund> findByPaymentIdOrderByCreatedAtDesc(UUID paymentId);

    List<Refund> findByPaymentIdAndStatusIn(UUID paymentId, List<RefundStatus> statuses);
}
