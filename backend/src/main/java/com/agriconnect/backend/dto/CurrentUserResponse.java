package com.agriconnect.backend.dto;

public record CurrentUserResponse(
        String userId,
        String email,
        String role
) {
}