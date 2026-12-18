package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AssistantQueryRequest(
        @NotBlank(message = "Question or preference prompt is required")
        @Size(max = 1000, message = "Prompt must be at most 1000 characters")
        String prompt,
        @Size(max = 300, message = "Preference note must be at most 300 characters")
        String preferenceNote
) {
}
