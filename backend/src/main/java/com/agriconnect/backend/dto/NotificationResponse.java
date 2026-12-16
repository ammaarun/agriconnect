package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.NotificationType;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        NotificationType type,
        String title,
        String message,
        UUID referenceId,
        boolean read,
        Instant readAt,
        Instant createdAt
) {
}
