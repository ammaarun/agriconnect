package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ComplaintStatus;

import java.time.Instant;
import java.util.UUID;

public record ComplaintResponse(
        UUID id,
        UUID userId,
        String customerName,
        UUID orderId,
        String orderNumber,
        String subject,
        String description,
        ComplaintStatus status,
        String adminResponse,
        String resolvedByName,
        Instant resolvedAt,
        Instant createdAt
) {
}
