package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FarmerOrderRepository extends JpaRepository<FarmerOrder, UUID> {

    @EntityGraph(attributePaths = {"order", "order.user", "farmer"})
    Page<FarmerOrder> findByFarmerId(UUID farmerId, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "farmer"})
    Page<FarmerOrder> findByFarmerIdAndStatus(UUID farmerId, FarmerOrderStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "farmer", "items", "items.product"})
    Optional<FarmerOrder> findWithDetailsById(UUID id);

    @EntityGraph(attributePaths = {"farmer", "items", "items.product"})
    List<FarmerOrder> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    List<FarmerOrder> findByOrderIdIn(Collection<UUID> orderIds);
}
