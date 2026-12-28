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
}
