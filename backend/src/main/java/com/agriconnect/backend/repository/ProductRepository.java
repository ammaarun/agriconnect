package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    interface CategorySupplyRow {
        String getCategoryName();

        FarmingType getFarmingType();

        long getProductCount();

        long getLowStockCount();

        long getDistinctFarmers();
    }

    interface RegionalSupplyRow {
        String getStateName();

        String getCategoryName();

        long getDistinctFarmers();
    }

    interface ProductActivityRow {
        UUID getProductId();

        long getDistinctConsumers();

        long getSignalWeight();

        double getAvgRating();

        long getDistinctReviewers();
    }

    @EntityGraph(attributePaths = {"farmer", "farmer.user", "category"})
    Optional<Product> findWithDetailsById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p JOIN FETCH p.farmer WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p JOIN FETCH p.farmer f JOIN FETCH f.user JOIN FETCH p.category WHERE p.id IN :ids ORDER BY p.id ASC")
    List<Product> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

    @Override
    @EntityGraph(attributePaths = {"farmer", "farmer.user", "category"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);

    long countByApprovalStatusAndActiveTrue(ApprovalStatus approvalStatus);

    long countByFarmerIdAndActiveTrue(UUID farmerId);

    long countByFarmerIdAndApprovalStatusAndActiveTrue(UUID farmerId, ApprovalStatus approvalStatus);

    long countByFarmerIdAndActiveTrueAndAvailableQuantityGreaterThanAndAvailableQuantityLessThanEqual(
            UUID farmerId, BigDecimal minExclusive, BigDecimal maxInclusive);

    long countByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqual(UUID farmerId, BigDecimal threshold);

    long countByFarmerIdAndActiveTrueAndExpiryDateBetween(UUID farmerId, LocalDate fromInclusive, LocalDate toInclusive);

    long countByFarmerIdAndActiveTrueAndAvailableQuantityGreaterThan(UUID farmerId, BigDecimal threshold);

    @Query("SELECT COALESCE(SUM(p.availableQuantity), 0) FROM Product p WHERE p.farmer.id = :farmerId AND p.active = true")
    BigDecimal sumAvailableQuantityByFarmerIdAndActiveTrue(@Param("farmerId") UUID farmerId);

    @Query("""
            SELECT c.name
            FROM Product p
            JOIN p.category c
            WHERE p.farmer.id = :farmerId
              AND p.active = true
              AND p.approvalStatus = :approved
              AND c.active = true
            GROUP BY c.name
            ORDER BY COUNT(p.id) DESC, c.name ASC
            """)
    List<String> findTopCategoryNamesByFarmerId(@Param("farmerId") UUID farmerId,
                                                @Param("approved") ApprovalStatus approved);

    @EntityGraph(attributePaths = {"farmer", "farmer.user", "category"})
    List<Product> findTop5ByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqualOrderByAvailableQuantityAsc(
            UUID farmerId, BigDecimal threshold);

    @EntityGraph(attributePaths = {"category"})
    List<Product> findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(UUID farmerId);

    @Query("""
            SELECT c.name AS categoryName,
                   p.farmingType AS farmingType,
                   COUNT(p.id) AS productCount,
                   SUM(CASE WHEN p.availableQuantity <= :lowThreshold THEN 1 ELSE 0 END) AS lowStockCount,
                   COUNT(DISTINCT p.farmer.id) AS distinctFarmers
            FROM Product p
            JOIN p.category c
            WHERE p.approvalStatus = :approved
              AND p.active = true
              AND c.active = true
            GROUP BY c.name, p.farmingType
            """)
    List<CategorySupplyRow> summarizeSupplyByCategoryAndFarmingType(
            @Param("approved") ApprovalStatus approved,
            @Param("lowThreshold") BigDecimal lowThreshold);

    @Query("""
            SELECT TRIM(p.farmer.state) AS stateName,
                   c.name AS categoryName,
                   COUNT(DISTINCT p.farmer.id) AS distinctFarmers
            FROM Product p
            JOIN p.category c
            WHERE p.approvalStatus = :approved
              AND p.active = true
              AND c.active = true
              AND p.farmer.approvalStatus = :approved
              AND p.farmer.state IS NOT NULL
              AND TRIM(p.farmer.state) <> ''
            GROUP BY TRIM(p.farmer.state), c.name
            HAVING COUNT(DISTINCT p.farmer.id) >= :minDistinctFarmers
            ORDER BY COUNT(DISTINCT p.farmer.id) DESC, TRIM(p.farmer.state) ASC
            """)
    List<RegionalSupplyRow> summarizeRegionalSupplyByState(
            @Param("approved") ApprovalStatus approved,
            @Param("minDistinctFarmers") long minDistinctFarmers);

    @Query(value = """
            WITH consumer_signals AS (
                SELECT oi.product_id AS product_id, o.user_id AS user_id, 5 AS weight
                FROM order_items oi
                JOIN farmer_orders fo ON fo.id = oi.farmer_order_id
                JOIN orders o ON o.id = fo.order_id
                WHERE o.status <> 'CANCELLED'
                UNION ALL
                SELECT ci.product_id AS product_id, c.user_id AS user_id, 3 AS weight
                FROM cart_items ci
                JOIN cart c ON c.id = ci.cart_id
                UNION ALL
                SELECT wi.product_id AS product_id, w.user_id AS user_id, 2 AS weight
                FROM wishlist_items wi
                JOIN wishlist w ON w.id = wi.wishlist_id
                UNION ALL
                SELECT r.product_id AS product_id, r.user_id AS user_id, 2 AS weight
                FROM reviews r
                WHERE r.status = 'VISIBLE'
            ),
            review_stats AS (
                SELECT r.product_id AS product_id,
                       COALESCE(AVG(r.rating), 0) AS avg_rating,
                       COUNT(DISTINCT r.user_id) AS distinct_reviewers
                FROM reviews r
                WHERE r.status = 'VISIBLE'
                GROUP BY r.product_id
            )
            SELECT p.id AS productId,
                   COUNT(DISTINCT cs.user_id) AS distinctConsumers,
                   COALESCE(SUM(cs.weight), 0) AS signalWeight,
                   COALESCE(MAX(rs.avg_rating), 0) AS avgRating,
                   COALESCE(MAX(rs.distinct_reviewers), 0) AS distinctReviewers
            FROM products p
            JOIN categories cat ON cat.id = p.category_id
            JOIN farmer_profiles fp ON fp.id = p.farmer_id
            JOIN users fu ON fu.id = fp.user_id
            LEFT JOIN consumer_signals cs ON cs.product_id = p.id
            LEFT JOIN review_stats rs ON rs.product_id = p.id
            WHERE p.approval_status = 'APPROVED'
              AND p.is_active = TRUE
              AND cat.is_active = TRUE
              AND fp.approval_status = 'APPROVED'
              AND fu.status = 'ACTIVE'
            GROUP BY p.id
            """, nativeQuery = true)
    List<ProductActivityRow> summarizePublicProductActivity();
}
