package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AddCartItemRequest;
import com.agriconnect.backend.dto.CartResponse;
import com.agriconnect.backend.dto.UpdateCartItemRequest;
import com.agriconnect.backend.service.CartService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
// The consumer is identified from the JWT subject.
@RestController
@RequestMapping("/api/consumer/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse getCart(@AuthenticationPrincipal Jwt jwt) {
        return cartService.getCart(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/items")
    public CartResponse addItem(@AuthenticationPrincipal Jwt jwt,
                                @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(UUID.fromString(jwt.getSubject()), request);
    }

    @PutMapping("/items/{productId}")
    public CartResponse updateItemQuantity(@AuthenticationPrincipal Jwt jwt,
                                           @PathVariable UUID productId,
                                           @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateItemQuantity(UUID.fromString(jwt.getSubject()), productId, request);
    }

    @DeleteMapping("/items/{productId}")
    public CartResponse removeItem(@AuthenticationPrincipal Jwt jwt,
                                   @PathVariable UUID productId) {
        return cartService.removeItem(UUID.fromString(jwt.getSubject()), productId);
    }

    @DeleteMapping
    public CartResponse clearCart(@AuthenticationPrincipal Jwt jwt) {
        return cartService.clearCart(UUID.fromString(jwt.getSubject()));
    }
}
