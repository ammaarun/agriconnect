package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.UUID;

public record MekoArtifactSummaryResponse(
        UUID id,
        String contextScope,
        String artifactType,
        String artifactKey,
        String datapackId,
        String agentId,
        String conversationId,
        String externalId,
        String schemaVersion,
        String status,
        int retryCount,
        String lastError,
        Instant expiresAt,
        Instant updatedAt
) {
}
