package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CheckoutPreviewRequest;
import com.agriconnect.backend.dto.CheckoutPreviewResponse;
import com.agriconnect.backend.service.CheckoutService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/checkout")
public class CheckoutController {

    private final CheckoutService checkoutService;

    public CheckoutController(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @PostMapping("/preview")
    public CheckoutPreviewResponse preview(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CheckoutPreviewRequest request) {
        return checkoutService.preview(UUID.fromString(jwt.getSubject()), request, idempotencyKey);
    }
}
