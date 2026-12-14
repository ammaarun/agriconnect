package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.UpdateFarmerProfileRequest;

import java.util.UUID;

public interface FarmerProfileService {

    FarmerProfileResponse getMyProfile(UUID userId);

    FarmerProfileResponse updateMyProfile(UUID userId, UpdateFarmerProfileRequest request);
}