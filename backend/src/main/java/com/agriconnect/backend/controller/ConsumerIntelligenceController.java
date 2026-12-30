package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ConsumerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.service.ConsumerIntelligenceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Consumer intelligence dashboard endpoints protected by ROLE_CONSUMER in SecurityConfig.
 */
@RestController
@RequestMapping("/api/consumer/intelligence")
public class ConsumerIntelligenceController {

    private final ConsumerIntelligenceService consumerIntelligenceService;

    public ConsumerIntelligenceController(ConsumerIntelligenceService consumerIntelligenceService) {
        this.consumerIntelligenceService = consumerIntelligenceService;
    }

    @GetMapping("/overview")
    public ConsumerIntelligenceOverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
        return consumerIntelligenceService.getOverview(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/cart-suggestions")
    public List<ProductRecommendationResponse> cartSuggestions(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "4") int limit) {
        return consumerIntelligenceService.getSmartCartSuggestions(UUID.fromString(jwt.getSubject()), limit);
    }
}
