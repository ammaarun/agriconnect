package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.AssistantResponse;

import java.util.UUID;

public interface ConsumerAssistantService {

    AssistantResponse ask(UUID consumerUserId, AssistantQueryRequest request);
}
