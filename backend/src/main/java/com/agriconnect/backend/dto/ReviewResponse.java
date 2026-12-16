package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ReviewStatus;

import java.time.Instant;
import java.util.UUID;

public record ReviewResponse(
        UUID id,
        UUID productId,
        String productName,
        UUID userId,
        String reviewerName,
        int rating,
        String comment,
        ReviewStatus status,
        Instant createdAt
) {
}
