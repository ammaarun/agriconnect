package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;

import java.util.UUID;

public interface FarmerIntelligenceService {

    FarmerIntelligenceOverviewResponse getOverview(UUID farmerUserId);

    FarmerInventoryInsightResponse getInventoryInsights(UUID farmerUserId, int windowDays);

    FarmerSalesAnalyticsResponse getSalesAnalytics(UUID farmerUserId, int windowDays);
}
