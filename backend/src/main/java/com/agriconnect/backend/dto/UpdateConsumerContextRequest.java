package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateConsumerContextRequest(
        ContextFarmingPreference farmingPreference,
        ContextBudgetBand budgetBand,
        @Size(max = 10, message = "At most 10 preferred categories may be saved")
        List<@Size(max = 45) String> preferredCategories,
        @Size(max = 6, message = "At most 6 preferred units may be saved")
        List<@Size(max = 20) String> preferredUnits,
        @Size(max = 10, message = "At most 10 quality tags may be saved")
        List<@Size(max = 30) String> qualityTags,
        @Size(max = 300, message = "Preference note must be at most 300 characters")
        String note
) {
}
