package com.agriconnect.backend.dto;

import java.util.UUID;

public record PublicCategoryInfo(
        UUID id,
        String name,
        String slug
) {
}
