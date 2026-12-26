package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.dto.ContextBridgeReportResponse;
import com.agriconnect.backend.dto.FarmerDemandInsightsResponse;
import com.agriconnect.backend.dto.MekoArtifactSummaryResponse;

import java.util.List;
import java.util.UUID;

public interface ContextBridgeService {

    ContextBridgeReportResponse previewDemandBridge();

    ContextBridgeReportResponse publishApprovedDemandBridge(UUID adminUserId);

    FarmerDemandInsightsResponse getFarmerDemandInsights(UUID farmerUserId);

    List<MekoArtifactSummaryResponse> listBridgeArtifacts();

    ArtifactReconcileReportResponse expireStaleBridgeArtifacts();
}
