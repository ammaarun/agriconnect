package com.agriconnect.backend.dto;

public record MekoStatusResponse(
        boolean configured,
        boolean connected,
        String mcpUrl,
        int datapackCount,
        int toolCount,
        String message
) {
}
