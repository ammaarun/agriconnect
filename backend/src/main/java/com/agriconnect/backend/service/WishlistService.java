package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AddWishlistItemRequest;
import com.agriconnect.backend.dto.WishlistResponse;

import java.util.UUID;

public interface WishlistService {

    WishlistResponse getWishlist(UUID userId);

    WishlistResponse addItem(UUID userId, AddWishlistItemRequest request);

    WishlistResponse removeItem(UUID userId, UUID productId);
}
