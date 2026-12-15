package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateCategoryRequest(

        @NotBlank(message = "Category name is required")
        @Size(max = 100, message = "Name must be at most 100 characters")
        @Pattern(regexp = ".*[A-Za-z0-9].*",
                message = "Name must contain at least one letter or digit (A-Z, 0-9)")
        String name,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        @Size(max = 500, message = "Image URL must be at most 500 characters")
        @Pattern(regexp = "^https?://\\S+$", message = "Image URL must start with http:// or https://")
        String imageUrl,

        @NotNull(message = "Active flag is required")
        Boolean active
) {
}