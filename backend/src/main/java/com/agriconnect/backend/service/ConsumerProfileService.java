package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ConsumerProfileResponse;
import com.agriconnect.backend.dto.MessageResponse;
import com.agriconnect.backend.dto.UpdateConsumerProfileRequest;

import java.util.UUID;

public interface ConsumerProfileService {

    ConsumerProfileResponse getMyProfile(UUID userId);

    ConsumerProfileResponse updateMyProfile(UUID userId, UpdateConsumerProfileRequest request);

    MessageResponse changePassword(UUID userId, ChangePasswordRequest request);
}
