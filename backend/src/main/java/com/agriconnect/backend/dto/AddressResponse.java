package com.agriconnect.backend.dto;

import java.time.Instant;
import java.util.UUID;

public record AddressResponse(
        UUID id,
        String label,
        String recipientName,
        String phone,
        String addressLine1,
        String addressLine2,
        String city,
        String district,
        String state,
        String pincode,
        boolean defaultAddress,
        boolean serviceable,
        Instant createdAt,
        Instant updatedAt
) {
}
