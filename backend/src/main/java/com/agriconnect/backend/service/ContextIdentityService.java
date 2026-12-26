package com.agriconnect.backend.service;

import java.util.UUID;

public interface ContextIdentityService {

    String deriveFarmerAgentKey(UUID farmerUserId, int rotationNonce);

    String sha256Hex(String content);
}
