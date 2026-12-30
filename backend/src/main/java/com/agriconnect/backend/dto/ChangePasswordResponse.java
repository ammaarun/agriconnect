package com.agriconnect.backend.dto;

public record ChangePasswordResponse(
        String message,
        boolean reauthenticationRecommended
) {
}
