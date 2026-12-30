package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductListingAssistantResponse(
        int qualityScore,
        String qualityTier,
        List<ListingQualityCheck> qualityChecks,
        String suggestedTitle,
        String suggestedDescription,
        UUID suggestedCategoryId,
        String suggestedCategoryName,
        String categorySuggestionReason,
        List<String> suggestedKeywords,
        boolean geminiUsed,
        boolean zeroFabricationGuardApplied,
        boolean requiresFarmerApproval,
        Instant generatedAt
) {
    public enum CheckStatus {
        PASS,
        WARN,
        IMPROVE
    }

    public record ListingQualityCheck(
            String field,
            CheckStatus status,
            String message
    ) {
    }
}
