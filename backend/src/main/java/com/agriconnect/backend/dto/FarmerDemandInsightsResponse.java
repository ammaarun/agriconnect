package com.agriconnect.backend.dto;

import java.util.List;

public record FarmerDemandInsightsResponse(
        String farmerDatapackId,
        boolean mekoConfigured,
        boolean mekoConnected,
        List<String> mekoKnowledgeBaseHits,
        List<String> mekoMemoryHits,
        List<CategoryDemandSignalResponse> demandSignals,
        List<String> topSanitizedSearchTopics,
        List<String> lowStockAlerts,
        List<String> recommendedActions,
        boolean privacyFiltered
) {
}
