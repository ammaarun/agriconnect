package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ConsumerProfileResponse;
import com.agriconnect.backend.dto.MessageResponse;
import com.agriconnect.backend.dto.UpdateConsumerProfileRequest;
import com.agriconnect.backend.service.ConsumerProfileService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
// The consumer is identified from the JWT subject, never from a request parameter.
@RestController
@RequestMapping("/api/consumer/profile")
public class ConsumerProfileController {

    private final ConsumerProfileService consumerProfileService;

    public ConsumerProfileController(ConsumerProfileService consumerProfileService) {
        this.consumerProfileService = consumerProfileService;
    }

    @GetMapping
    public ConsumerProfileResponse getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        return consumerProfileService.getMyProfile(UUID.fromString(jwt.getSubject()));
    }

    @PutMapping
    public ConsumerProfileResponse updateMyProfile(@AuthenticationPrincipal Jwt jwt,
                                                   @Valid @RequestBody UpdateConsumerProfileRequest request) {
        return consumerProfileService.updateMyProfile(UUID.fromString(jwt.getSubject()), request);
    }

    @PatchMapping("/password")
    public MessageResponse changePassword(@AuthenticationPrincipal Jwt jwt,
                                          @Valid @RequestBody ChangePasswordRequest request) {
        return consumerProfileService.changePassword(UUID.fromString(jwt.getSubject()), request);
    }
}
