package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.Role;

import java.util.UUID;

public record RegistrationResponse(
        UUID userId,
        String email,
        String fullName,
        Role role,
        String message
) {
}