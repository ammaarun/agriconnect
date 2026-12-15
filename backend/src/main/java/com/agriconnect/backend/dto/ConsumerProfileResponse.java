package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.UUID;

public record ConsumerProfileResponse(
        UUID id,
        UUID userId,
        String fullName,
        String email,
        String phone,
        Instant createdAt,
        Instant updatedAt
) {
}
