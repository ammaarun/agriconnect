package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CreateReviewRequest;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductReviewsSummaryResponse;
import com.agriconnect.backend.dto.ReviewResponse;
import com.agriconnect.backend.enums.ReviewStatus;

import java.util.UUID;

public interface ReviewService {

    ReviewResponse create(UUID userId, CreateReviewRequest request);

    ProductReviewsSummaryResponse listPublicProductReviews(UUID productId, int page, int size);

    PageResponse<ReviewResponse> listAdminReviews(ReviewStatus status, int page, int size);

    ReviewResponse updateVisibility(UUID reviewId, ReviewStatus status);
}
