package com.agriconnect.backend.dto;

import java.util.List;

public record AssistantResponse(
        String reply,
        String datapackId,
        List<String> memoriesRecalled,
        String memorySaved,
        List<PublicProductSummaryResponse> recommendedProducts,
        boolean usedGemini
) {
}
