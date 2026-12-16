package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.OrderItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    @EntityGraph(attributePaths = {"farmerOrder", "farmerOrder.order", "farmerOrder.order.user", "product"})
    Optional<OrderItem> findWithOrderById(UUID id);
}
