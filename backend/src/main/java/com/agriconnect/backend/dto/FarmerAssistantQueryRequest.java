package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FarmerAssistantQueryRequest(
        @NotBlank(message = "Question is required")
        @Size(max = 500, message = "Question cannot exceed 500 characters")
        String prompt,

        @Size(max = 80, message = "Focus area cannot exceed 80 characters")
        String focusArea
) {
}
