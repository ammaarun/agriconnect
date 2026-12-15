package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.UUID;

public record ProductImageResponse(
        UUID id,
        UUID productId,
        String imageUrl,
        boolean primary,
        int sortOrder,
        Instant createdAt
) {
}
