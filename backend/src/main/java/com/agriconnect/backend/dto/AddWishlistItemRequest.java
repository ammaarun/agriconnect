package com.agriconnect.backend.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AddWishlistItemRequest(

        @NotNull(message = "Product ID is required")
        UUID productId
) {
}
