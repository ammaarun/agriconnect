package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.UpdateFarmerProfileRequest;
import com.agriconnect.backend.service.FarmerProfileService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the FARMER role reach /api/farmer/** (see SecurityConfig).
// The farmer is identified by the token, never by an ID sent in the request.
@RestController
@RequestMapping("/api/farmer/profile")
public class FarmerProfileController {

    private final FarmerProfileService farmerProfileService;

    public FarmerProfileController(FarmerProfileService farmerProfileService) {
        this.farmerProfileService = farmerProfileService;
    }

    @GetMapping
    public FarmerProfileResponse getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        return farmerProfileService.getMyProfile(UUID.fromString(jwt.getSubject()));
    }

    @PutMapping
    public FarmerProfileResponse updateMyProfile(@AuthenticationPrincipal Jwt jwt,
                                                 @Valid @RequestBody UpdateFarmerProfileRequest request) {
        return farmerProfileService.updateMyProfile(UUID.fromString(jwt.getSubject()), request);
    }
}