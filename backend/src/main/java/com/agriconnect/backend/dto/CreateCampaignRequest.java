package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateCampaignRequest(
        UUID targetProductId,
        @NotBlank(message = "Campaign objective is required")
        @Size(max = 300, message = "Objective must be at most 300 characters")
        String objective,
        @Size(max = 1000, message = "Optional focus notes must be at most 1000 characters")
        String audienceHint
) {
}
