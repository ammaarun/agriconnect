package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.List;

public record ConsumerContextResponse(
        boolean hasSavedContext,
        String farmingPreference,
        String budgetBand,
        List<String> preferredCategories,
        List<String> preferredUnits,
        List<String> qualityTags,
        String sanitizedNote,
        List<String> postgresAffinities,
        int version,
        Instant updatedAt,
        Instant expiresAt,
        boolean privateToAccount
) {
}
