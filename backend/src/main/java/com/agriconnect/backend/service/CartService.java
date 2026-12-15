package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AddCartItemRequest;
import com.agriconnect.backend.dto.CartResponse;
import com.agriconnect.backend.dto.UpdateCartItemRequest;

import java.util.UUID;

public interface CartService {

    CartResponse getCart(UUID userId);

    CartResponse addItem(UUID userId, AddCartItemRequest request);

    CartResponse updateItemQuantity(UUID userId, UUID productId, UpdateCartItemRequest request);

    CartResponse removeItem(UUID userId, UUID productId);

    CartResponse clearCart(UUID userId);
}
