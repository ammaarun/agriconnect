package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.MarketingCampaign;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MarketingCampaignRepository extends JpaRepository<MarketingCampaign, UUID> {

    @EntityGraph(attributePaths = {"farmer", "targetProduct"})
    List<MarketingCampaign> findByFarmerIdOrderByCycleNumberDesc(UUID farmerId);

    @EntityGraph(attributePaths = {"farmer", "targetProduct"})
    Optional<MarketingCampaign> findWithDetailsById(UUID id);

    int countByFarmerId(UUID farmerId);
}
