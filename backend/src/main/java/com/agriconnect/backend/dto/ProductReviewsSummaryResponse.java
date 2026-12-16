package com.agriconnect.backend.dto;

import java.util.UUID;

public record ProductReviewsSummaryResponse(
        UUID productId,
        double averageRating,
        long totalReviews,
        PageResponse<ReviewResponse> reviews
) {
}
