package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CreateCampaignRequest;
import com.agriconnect.backend.dto.FarmerDemandInsightsResponse;
import com.agriconnect.backend.dto.MarketingCampaignResponse;
import com.agriconnect.backend.dto.MekoStatusResponse;
import com.agriconnect.backend.dto.RecordCampaignOutcomeRequest;
import com.agriconnect.backend.service.AgenticMarketingService;
import com.agriconnect.backend.service.ContextBridgeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/farmer/marketing")
public class FarmerMarketingController {

    private final AgenticMarketingService agenticMarketingService;
    private final ContextBridgeService contextBridgeService;

    public FarmerMarketingController(AgenticMarketingService agenticMarketingService,
                                     ContextBridgeService contextBridgeService) {
        this.agenticMarketingService = agenticMarketingService;
        this.contextBridgeService = contextBridgeService;
    }

    @GetMapping("/status")
    public MekoStatusResponse status() {
        return agenticMarketingService.getMekoStatus();
    }

    @GetMapping("/demand-insights")
    public FarmerDemandInsightsResponse demandInsights(@AuthenticationPrincipal Jwt jwt) {
        return contextBridgeService.getFarmerDemandInsights(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/campaigns")
    public List<MarketingCampaignResponse> listCampaigns(@AuthenticationPrincipal Jwt jwt) {
        return agenticMarketingService.listCampaigns(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/campaigns/generate")
    public ResponseEntity<MarketingCampaignResponse> generate(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateCampaignRequest request) {
        MarketingCampaignResponse response = agenticMarketingService.generateCampaign(
                UUID.fromString(jwt.getSubject()), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/campaigns/{campaignId}/outcome")
    public MarketingCampaignResponse recordOutcome(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID campaignId,
            @Valid @RequestBody RecordCampaignOutcomeRequest request) {
        return agenticMarketingService.recordOutcome(
                UUID.fromString(jwt.getSubject()), campaignId, request);
    }
}
