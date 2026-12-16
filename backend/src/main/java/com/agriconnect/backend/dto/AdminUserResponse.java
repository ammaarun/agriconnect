package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.Role;

import java.time.Instant;
import java.util.UUID;

public record AdminUserResponse(
        UUID id,
        String fullName,
        String email,
        String phone,
        Role role,
        AccountStatus status,
        Instant createdAt
) {
}
