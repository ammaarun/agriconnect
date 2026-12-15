package com.agriconnect.backend.dto;

import java.util.UUID;

public record PublicFarmerInfo(
        UUID id,
        String farmName,
        String farmDescription,
        String farmerName,
        String city,
        String district,
        String state
) {
}
