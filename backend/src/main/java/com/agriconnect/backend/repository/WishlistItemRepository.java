package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.enums.FarmingType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, UUID> {

    interface WishlistInterestRow {
        String getCategoryName();

        FarmingType getFarmingType();

        long getItemCount();

        long getDistinctConsumers();
    }

    @EntityGraph(attributePaths = {"product", "product.farmer", "product.farmer.user", "product.category"})
    List<WishlistItem> findByWishlistIdOrderByCreatedAtAsc(UUID wishlistId);

    Optional<WishlistItem> findByWishlistIdAndProductId(UUID wishlistId, UUID productId);

    boolean existsByWishlistIdAndProductId(UUID wishlistId, UUID productId);

    long countByWishlistUserId(UUID userId);

    @Query("""
            SELECT c.name AS categoryName,
                   p.farmingType AS farmingType,
                   COUNT(wi.id) AS itemCount,
                   COUNT(DISTINCT w.user.id) AS distinctConsumers
            FROM WishlistItem wi
            JOIN wi.wishlist w
            JOIN wi.product p
            JOIN p.category c
            GROUP BY c.name, p.farmingType
            """)
    List<WishlistInterestRow> summarizeWishlistByCategoryAndFarmingType();

    @Query("""
            SELECT DISTINCT c.name
            FROM WishlistItem wi
            JOIN wi.wishlist w
            JOIN wi.product p
            JOIN p.category c
            WHERE w.user.id = :userId
            """)
    List<String> findPreferredCategoryNamesByUserId(@Param("userId") UUID userId);
}
