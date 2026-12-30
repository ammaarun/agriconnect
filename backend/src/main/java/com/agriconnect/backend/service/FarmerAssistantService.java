package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerAssistantQueryRequest;
import com.agriconnect.backend.dto.FarmerAssistantResponse;

import java.util.UUID;

public interface FarmerAssistantService {

    FarmerAssistantResponse ask(UUID farmerUserId, FarmerAssistantQueryRequest request);
}
