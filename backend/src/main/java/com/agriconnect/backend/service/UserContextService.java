package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.FarmerContextResponse;
import com.agriconnect.backend.dto.UpdateConsumerContextRequest;
import com.agriconnect.backend.dto.UpdateFarmerContextRequest;
import com.agriconnect.backend.entity.UserContextPreference;

import java.util.Optional;
import java.util.UUID;

public interface UserContextService {

    ConsumerContextResponse getConsumerContext(UUID consumerUserId);

    ConsumerContextResponse updateConsumerContext(UUID consumerUserId, UpdateConsumerContextRequest request);

    Optional<UserContextPreference> recordConsumerChatPreferenceNote(UUID consumerUserId, String rawPreferenceNote);

    ConsumerContextResponse clearConsumerContext(UUID consumerUserId);

    FarmerContextResponse getFarmerContext(UUID farmerUserId);

    FarmerContextResponse updateFarmerContext(UUID farmerUserId, UpdateFarmerContextRequest request);

    FarmerContextResponse resetFarmerContext(UUID farmerUserId);

    String resolveOrAssignFarmerAgentKey(UUID farmerUserId);
}
