package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ConsumerDashboardResponse;
import com.agriconnect.backend.service.DashboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/dashboard")
public class ConsumerDashboardController {

    private final DashboardService dashboardService;

    public ConsumerDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public ConsumerDashboardResponse getDashboard(@AuthenticationPrincipal Jwt jwt) {
        return dashboardService.getConsumerDashboard(UUID.fromString(jwt.getSubject()));
    }
}
