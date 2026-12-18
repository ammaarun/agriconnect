package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CreateCampaignRequest;
import com.agriconnect.backend.dto.MarketingCampaignResponse;
import com.agriconnect.backend.dto.MekoStatusResponse;
import com.agriconnect.backend.dto.RecordCampaignOutcomeRequest;

import java.util.List;
import java.util.UUID;

public interface AgenticMarketingService {

    MekoStatusResponse getMekoStatus();

    List<MarketingCampaignResponse> listCampaigns(UUID farmerUserId);

    MarketingCampaignResponse generateCampaign(UUID farmerUserId, CreateCampaignRequest request);

    MarketingCampaignResponse recordOutcome(UUID farmerUserId, UUID campaignId, RecordCampaignOutcomeRequest request);
}
