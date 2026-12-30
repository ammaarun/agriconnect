package com.agriconnect.backend.dto;

import java.util.List;

public record AssistantResponse(
        String reply,
        String datapackId,
        List<String> memoriesRecalled,
        String memorySaved,
        List<PublicProductSummaryResponse> recommendedProducts,
        boolean usedGemini,
        List<String> knowledgeBaseHits,
        List<String> postgresPreferences,
        boolean piiSanitized,
        String detectedIntent,
        List<String> actionNotes
) {
    public AssistantResponse(
            String reply,
            String datapackId,
            List<String> memoriesRecalled,
            String memorySaved,
            List<PublicProductSummaryResponse> recommendedProducts,
            boolean usedGemini) {
        this(reply, datapackId, memoriesRecalled, memorySaved, recommendedProducts, usedGemini,
                List.of(), List.of(), true, "DISCOVERY", List.of());
    }

    public AssistantResponse(
            String reply,
            String datapackId,
            List<String> memoriesRecalled,
            String memorySaved,
            List<PublicProductSummaryResponse> recommendedProducts,
            boolean usedGemini,
            List<String> knowledgeBaseHits,
            List<String> postgresPreferences,
            boolean piiSanitized) {
        this(reply, datapackId, memoriesRecalled, memorySaved, recommendedProducts, usedGemini,
                knowledgeBaseHits, postgresPreferences, piiSanitized, "DISCOVERY", List.of());
    }
}
