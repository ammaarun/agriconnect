package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ImageStorageProvider;

import java.time.Instant;
import java.util.UUID;

public record ProductImageResponse(
        UUID id,
        UUID productId,
        String imageUrl,
        boolean primary,
        int sortOrder,
        Instant createdAt,
        ImageStorageProvider storageProvider
) {
    public ProductImageResponse(
            UUID id,
            UUID productId,
            String imageUrl,
            boolean primary,
            int sortOrder,
            Instant createdAt
    ) {
        this(id, productId, imageUrl, primary, sortOrder, createdAt, ImageStorageProvider.LOCAL);
    }
}
