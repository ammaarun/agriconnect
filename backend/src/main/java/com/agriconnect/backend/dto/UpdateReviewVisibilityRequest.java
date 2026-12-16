package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ReviewStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateReviewVisibilityRequest(

        @NotNull(message = "Review status is required")
        ReviewStatus status
) {
}
