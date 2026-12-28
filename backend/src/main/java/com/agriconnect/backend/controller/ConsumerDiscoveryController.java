package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.service.ProductIntelligenceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/recommendations")
public class ConsumerDiscoveryController {

    private final ProductIntelligenceService productIntelligenceService;

    public ConsumerDiscoveryController(ProductIntelligenceService productIntelligenceService) {
        this.productIntelligenceService = productIntelligenceService;
    }

    @GetMapping
    public List<ProductRecommendationResponse> getRecommendations(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "8") int limit) {
        return productIntelligenceService.getConsumerRecommendations(
                UUID.fromString(jwt.getSubject()), limit);
    }
}
