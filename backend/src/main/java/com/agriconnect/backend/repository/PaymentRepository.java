package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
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

    @EntityGraph(attributePaths = {"order", "order.user"})
    Page<Payment> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user"})
    Page<Payment> findByStatusOrderByCreatedAtDesc(PaymentStatus status, Pageable pageable);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") PaymentStatus status);

    @Query("""
            SELECT DISTINCT p.order.id
            FROM Payment p
            WHERE p.status = :status
              AND EXISTS (
                  SELECT 1 FROM FarmerOrder fo
                  WHERE fo.order.id = p.order.id AND fo.farmer.id = :farmerId
              )
            """)
    List<UUID> findOrderIdsByFarmerIdAndPaymentStatus(@Param("farmerId") UUID farmerId,
                                                      @Param("status") PaymentStatus status);
}
