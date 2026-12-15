package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmerOrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateFarmerOrderStatusRequest(

        @NotNull(message = "Target status is required")
        FarmerOrderStatus status,

        @Size(max = 500, message = "Note must be at most 500 characters")
        String note
) {
}
