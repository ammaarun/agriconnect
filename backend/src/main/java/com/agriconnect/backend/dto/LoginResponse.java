package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.Role;

import java.util.UUID;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        UUID userId,
        String email,
        String fullName,
        Role role
) {
}