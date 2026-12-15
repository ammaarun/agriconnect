package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateProductRequest(

        @NotNull(message = "Category is required")
        UUID categoryId,

        @NotBlank(message = "Product name is required")
        @Size(max = 200, message = "Product name must be at most 200 characters")
        String name,

        @Size(max = 5000, message = "Description must be at most 5000 characters")
        String description,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be greater than zero")
        @Digits(integer = 8, fraction = 2, message = "Price must have at most 8 integer digits and 2 decimals")
        BigDecimal price,

        @NotNull(message = "Measurement unit is required")
        MeasurementUnit unit,

        @NotNull(message = "Available quantity is required")
        @DecimalMin(value = "0.00", message = "Stock cannot be negative")
        @Digits(integer = 8, fraction = 2, message = "Quantity must have at most 8 integer digits and 2 decimals")
        BigDecimal availableQuantity,

        LocalDate harvestDate,

        LocalDate expiryDate,

        FarmingType farmingType,

        @Size(max = 255, message = "Location must be at most 255 characters")
        String location
) {
}
