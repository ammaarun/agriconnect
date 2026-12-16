package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.CartItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    List<CartItem> findByCartIdOrderByCreatedAtAsc(UUID cartId);

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    Optional<CartItem> findByCartIdAndProductId(UUID cartId, UUID productId);

    void deleteByCartId(UUID cartId);

    long countByCartUserId(UUID userId);
}
