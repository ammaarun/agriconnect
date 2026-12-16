package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.FarmerDashboardResponse;
import com.agriconnect.backend.service.DashboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the FARMER role reach /api/farmer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/farmer/dashboard")
public class FarmerDashboardController {

    private final DashboardService dashboardService;

    public FarmerDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public FarmerDashboardResponse getDashboard(@AuthenticationPrincipal Jwt jwt) {
        return dashboardService.getFarmerDashboard(UUID.fromString(jwt.getSubject()));
    }
}
