package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.AssistantResponse;
import com.agriconnect.backend.service.ConsumerAssistantService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/consumer/assistant")
public class ConsumerAssistantController {

    private final ConsumerAssistantService consumerAssistantService;

    public ConsumerAssistantController(ConsumerAssistantService consumerAssistantService) {
        this.consumerAssistantService = consumerAssistantService;
    }

    @PostMapping("/ask")
    public AssistantResponse ask(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AssistantQueryRequest request) {
        return consumerAssistantService.ask(UUID.fromString(jwt.getSubject()), request);
    }
}
