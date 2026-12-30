package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ProductListingAssistantRequest;
import com.agriconnect.backend.dto.ProductListingAssistantResponse;

import java.util.UUID;

public interface ProductListingAssistantService {

    ProductListingAssistantResponse analyzeAndSuggest(UUID farmerUserId, ProductListingAssistantRequest request);
}
