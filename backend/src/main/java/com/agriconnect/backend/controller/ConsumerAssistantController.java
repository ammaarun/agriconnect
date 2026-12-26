package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.AssistantResponse;
import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.UpdateConsumerContextRequest;
import com.agriconnect.backend.service.ConsumerAssistantService;
import com.agriconnect.backend.service.UserContextService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/consumer/assistant")
public class ConsumerAssistantController {

    private final ConsumerAssistantService consumerAssistantService;
    private final UserContextService userContextService;

    public ConsumerAssistantController(ConsumerAssistantService consumerAssistantService,
                                       UserContextService userContextService) {
        this.consumerAssistantService = consumerAssistantService;
        this.userContextService = userContextService;
    }

    @PostMapping("/ask")
    public AssistantResponse ask(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AssistantQueryRequest request) {
        return consumerAssistantService.ask(UUID.fromString(jwt.getSubject()), request);
    }

    @GetMapping("/context")
    public ConsumerContextResponse getContext(@AuthenticationPrincipal Jwt jwt) {
        return userContextService.getConsumerContext(UUID.fromString(jwt.getSubject()));
    }

    @PutMapping("/context")
    public ConsumerContextResponse updateContext(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateConsumerContextRequest request) {
        return userContextService.updateConsumerContext(UUID.fromString(jwt.getSubject()), request);
    }

    @DeleteMapping("/context")
    public ConsumerContextResponse clearContext(@AuthenticationPrincipal Jwt jwt) {
        return userContextService.clearConsumerContext(UUID.fromString(jwt.getSubject()));
    }
}
