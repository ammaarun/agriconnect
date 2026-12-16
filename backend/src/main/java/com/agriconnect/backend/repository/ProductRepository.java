package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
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
}
