package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductImageRepository extends JpaRepository<ProductImage, UUID> {

    interface ProductImageCountRow {
        UUID getProductId();

        long getImageCount();
    }

    List<ProductImage> findByProductIdOrderBySortOrderAsc(UUID productId);

    List<ProductImage> findByProductIdInAndPrimaryImageTrue(Collection<UUID> productIds);

    Optional<ProductImage> findByIdAndProductId(UUID id, UUID productId);

    Optional<ProductImage> findByProductIdAndPrimaryImageTrue(UUID productId);

    long countByProductId(UUID productId);

    @Query("""
            SELECT pi.product.id AS productId,
                   COUNT(pi.id) AS imageCount
            FROM ProductImage pi
            WHERE pi.product.id IN :productIds
            GROUP BY pi.product.id
            """)
    List<ProductImageCountRow> countImagesByProductIds(@Param("productIds") Collection<UUID> productIds);
}
