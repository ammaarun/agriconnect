package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.FarmerOrderStatusHistory;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface FarmerOrderStatusHistoryRepository extends JpaRepository<FarmerOrderStatusHistory, UUID> {

    @EntityGraph(attributePaths = "changedBy")
    List<FarmerOrderStatusHistory> findByFarmerOrderIdInOrderByCreatedAtAsc(Collection<UUID> farmerOrderIds);

    @EntityGraph(attributePaths = "changedBy")
    List<FarmerOrderStatusHistory> findByFarmerOrderIdOrderByCreatedAtAsc(UUID farmerOrderId);
}
