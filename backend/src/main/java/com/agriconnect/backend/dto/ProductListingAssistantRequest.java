package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ProductListingAssistantRequest(
        UUID productId,

        @Size(max = 200, message = "Product name cannot exceed 200 characters")
        String name,

        UUID categoryId,

        @Size(max = 2000, message = "Description cannot exceed 2000 characters")
        String description,

        FarmingType farmingType,

        MeasurementUnit unit,

        @Size(max = 255, message = "Location cannot exceed 255 characters")
        String location,

        @Min(value = 0, message = "Image count cannot be negative")
        Integer imageCount
) {
}
