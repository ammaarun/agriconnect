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
    }

    @EntityGraph(attributePaths = {"farmer", "farmer.user", "category"})
    Optional<Product> findWithDetailsById(UUID id);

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

    @EntityGraph(attributePaths = {"farmer", "farmer.user", "category"})
    List<Product> findTop5ByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqualOrderByAvailableQuantityAsc(
            UUID farmerId, BigDecimal threshold);

    @Query("""
            SELECT c.name AS categoryName,
                   p.farmingType AS farmingType,
                   COUNT(p.id) AS productCount,
                   SUM(CASE WHEN p.availableQuantity <= :lowThreshold THEN 1 ELSE 0 END) AS lowStockCount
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
}
