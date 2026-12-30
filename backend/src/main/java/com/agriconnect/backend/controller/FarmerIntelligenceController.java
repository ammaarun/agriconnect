package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.FarmerAssistantQueryRequest;
import com.agriconnect.backend.dto.FarmerAssistantResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;
import com.agriconnect.backend.dto.ProductListingAssistantRequest;
import com.agriconnect.backend.dto.ProductListingAssistantResponse;
import com.agriconnect.backend.service.FarmerAssistantService;
import com.agriconnect.backend.service.FarmerIntelligenceService;
import com.agriconnect.backend.service.ProductListingAssistantService;
import com.agriconnect.backend.util.InMemoryUserRateLimiter;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Farmer-only analytics and intelligence endpoints protected by ROLE_FARMER in SecurityConfig.
 */
@RestController
@RequestMapping("/api/farmer/intelligence")
public class FarmerIntelligenceController {

    private final FarmerIntelligenceService farmerIntelligenceService;
    private final FarmerAssistantService farmerAssistantService;
    private final ProductListingAssistantService productListingAssistantService;
    private final InMemoryUserRateLimiter rateLimiter;

    @Autowired
    public FarmerIntelligenceController(FarmerIntelligenceService farmerIntelligenceService,
                                        FarmerAssistantService farmerAssistantService,
                                        ProductListingAssistantService productListingAssistantService,
                                        InMemoryUserRateLimiter rateLimiter) {
        this.farmerIntelligenceService = farmerIntelligenceService;
        this.farmerAssistantService = farmerAssistantService;
        this.productListingAssistantService = productListingAssistantService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/overview")
    public FarmerIntelligenceOverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
        return farmerIntelligenceService.getOverview(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/inventory")
    public FarmerInventoryInsightResponse inventoryInsights(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "30") int windowDays) {
        return farmerIntelligenceService.getInventoryInsights(UUID.fromString(jwt.getSubject()), windowDays);
    }

    @GetMapping("/sales")
    public FarmerSalesAnalyticsResponse salesAnalytics(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "30") int windowDays) {
        return farmerIntelligenceService.getSalesAnalytics(UUID.fromString(jwt.getSubject()), windowDays);
    }

    @PostMapping("/assistant/ask")
    public FarmerAssistantResponse askAssistant(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody FarmerAssistantQueryRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(userId, "farmer-ai-assistant");
        }
        return farmerAssistantService.ask(userId, request);
    }

    @PostMapping("/listing-assistant")
    public ProductListingAssistantResponse listingAssistant(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ProductListingAssistantRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(userId, "farmer-listing-assistant");
        }
        return productListingAssistantService.analyzeAndSuggest(userId, request);
    }
}
