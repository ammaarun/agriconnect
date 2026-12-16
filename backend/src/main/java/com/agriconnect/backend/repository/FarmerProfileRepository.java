package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.enums.ApprovalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FarmerProfileRepository extends JpaRepository<FarmerProfile, UUID> {

    @EntityGraph(attributePaths = "user")
    Optional<FarmerProfile> findByUserId(UUID userId);

    // The entity graph loads each farmer's user in the same query (avoids one query per row)
    @EntityGraph(attributePaths = "user")
    Page<FarmerProfile> findByApprovalStatus(ApprovalStatus approvalStatus, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "user")
    Page<FarmerProfile> findAll(Pageable pageable);

    long countByApprovalStatus(ApprovalStatus approvalStatus);
}