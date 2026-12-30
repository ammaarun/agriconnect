package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.List;

public record FarmerAssistantResponse(
        String answer,
        String datapackId,
        String isolatedScopeKey,
        boolean mekoConnected,
        boolean geminiUsed,
        List<String> citedSignals,
        List<String> recommendedActions,
        boolean advisoryOnly,
        Instant generatedAt
) {
}
