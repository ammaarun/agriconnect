package com.agriconnect.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record UpdateFarmerContextRequest(
        @Size(max = 200, message = "Target segment hint must be at most 200 characters")
        String targetSegmentHint,
        @DecimalMin(value = "0.00", message = "Max discount cannot be negative")
        @DecimalMax(value = "50.00", message = "Max discount cannot exceed 50%")
        BigDecimal maxAcceptableDiscountPct,
        @Size(max = 150, message = "Seasonal focus must be at most 150 characters")
        String seasonalFocus,
        @Size(max = 10, message = "At most 10 surplus categories may be saved")
        List<@Size(max = 45) String> surplusCategories,
        Boolean autoApplyDemandBrief,
        @Size(max = 300, message = "Note must be at most 300 characters")
        String note
) {
}
