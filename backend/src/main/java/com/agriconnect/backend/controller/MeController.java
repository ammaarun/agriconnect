package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ChangePasswordResponse;
import com.agriconnect.backend.dto.CurrentUserResponse;
import com.agriconnect.backend.service.AuthService;
import com.agriconnect.backend.util.InMemoryUserRateLimiter;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private final AuthService authService;
    private final InMemoryUserRateLimiter rateLimiter;
    private final int passwordChangeLimitPerWindow;
    private final long windowSeconds;

    @Autowired
    public MeController(
            AuthService authService,
            InMemoryUserRateLimiter rateLimiter,
            @Value("${app.security.rate-limit.password-change-per-minute:5}") int passwordChangeLimitPerWindow,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
        this.passwordChangeLimitPerWindow = Math.max(1, passwordChangeLimitPerWindow);
        this.windowSeconds = Math.max(1L, windowSeconds);
    }

    @GetMapping
    public CurrentUserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return new CurrentUserResponse(
                jwt.getSubject(),
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("role"));
    }

    @PostMapping("/change-password")
    public ChangePasswordResponse changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ChangePasswordRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(userId, "me-change-password", passwordChangeLimitPerWindow, windowSeconds);
        }
        return authService.changePassword(userId, request);
    }
}