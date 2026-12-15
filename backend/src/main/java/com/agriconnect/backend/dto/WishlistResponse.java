package com.agriconnect.backend.dto;

import java.util.List;
import java.util.UUID;

public record WishlistResponse(
        UUID wishlistId,
        List<WishlistItemResponse> items,
        int itemCount
) {
}
