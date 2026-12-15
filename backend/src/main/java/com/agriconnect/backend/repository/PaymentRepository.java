package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.enums.PaymentStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    @EntityGraph(attributePaths = {"order", "order.user"})
    Optional<Payment> findWithOrderById(UUID id);

    @EntityGraph(attributePaths = {"order", "order.user"})
    Optional<Payment> findByRazorpayOrderId(String razorpayOrderId);

    List<Payment> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Optional<Payment> findFirstByOrderIdAndStatusOrderByCreatedAtDesc(UUID orderId, PaymentStatus status);

    boolean existsByOrderIdAndStatus(UUID orderId, PaymentStatus status);

    boolean existsByRazorpayPaymentId(String razorpayPaymentId);
}
