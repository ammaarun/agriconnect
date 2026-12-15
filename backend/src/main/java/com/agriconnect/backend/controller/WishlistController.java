package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AddWishlistItemRequest;
import com.agriconnect.backend.dto.WishlistResponse;
import com.agriconnect.backend.service.WishlistService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/wishlist")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    public WishlistResponse getWishlist(@AuthenticationPrincipal Jwt jwt) {
        return wishlistService.getWishlist(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/items")
    public WishlistResponse addItem(@AuthenticationPrincipal Jwt jwt,
                                    @Valid @RequestBody AddWishlistItemRequest request) {
        return wishlistService.addItem(UUID.fromString(jwt.getSubject()), request);
    }

    @DeleteMapping("/items/{productId}")
    public WishlistResponse removeItem(@AuthenticationPrincipal Jwt jwt,
                                       @PathVariable UUID productId) {
        return wishlistService.removeItem(UUID.fromString(jwt.getSubject()), productId);
    }
}
