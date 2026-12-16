package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.WishlistItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, UUID> {

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    List<WishlistItem> findByWishlistIdOrderByCreatedAtAsc(UUID wishlistId);

    Optional<WishlistItem> findByWishlistIdAndProductId(UUID wishlistId, UUID productId);

    boolean existsByWishlistIdAndProductId(UUID wishlistId, UUID productId);

    long countByWishlistUserId(UUID userId);
}
