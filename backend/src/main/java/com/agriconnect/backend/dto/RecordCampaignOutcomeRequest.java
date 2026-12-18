package com.agriconnect.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record RecordCampaignOutcomeRequest(
        @Min(value = 0, message = "Conversions count cannot be negative")
        int conversionsCount,
        @NotNull(message = "Revenue impact is required")
        @DecimalMin(value = "0.00", message = "Revenue impact cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Revenue impact must have at most 10 integer digits and 2 decimals")
        BigDecimal revenueImpact,
        @NotBlank(message = "Outcome notes are required for Meko self-learning")
        @Size(max = 1000, message = "Outcome notes must be at most 1000 characters")
        String outcomeNotes
) {
}
