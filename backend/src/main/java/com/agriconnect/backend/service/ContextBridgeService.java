package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ContextBridgeReportResponse;
import com.agriconnect.backend.dto.FarmerDemandInsightsResponse;

import java.util.UUID;

public interface ContextBridgeService {

    ContextBridgeReportResponse previewDemandBridge();

    ContextBridgeReportResponse publishApprovedDemandBridge(UUID adminUserId);

    FarmerDemandInsightsResponse getFarmerDemandInsights(UUID farmerUserId);
}
