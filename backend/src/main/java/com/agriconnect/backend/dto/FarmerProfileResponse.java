package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record FarmerProfileResponse(
        UUID id,
        UUID userId,
        String fullName,
        String email,
        String phone,
        String farmName,
        String farmDescription,
        String addressLine,
        String city,
        String district,
        String state,
        String pincode,
        BigDecimal latitude,
        BigDecimal longitude,
        ApprovalStatus approvalStatus,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt
) {
}