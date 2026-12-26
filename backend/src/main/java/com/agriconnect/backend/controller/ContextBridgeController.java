package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.dto.ContextBridgeReportResponse;
import com.agriconnect.backend.dto.MekoArtifactSummaryResponse;
import com.agriconnect.backend.service.ContextBridgeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/context-bridge")
public class ContextBridgeController {

    private final ContextBridgeService contextBridgeService;

    public ContextBridgeController(ContextBridgeService contextBridgeService) {
        this.contextBridgeService = contextBridgeService;
    }

    @GetMapping("/preview")
    public ContextBridgeReportResponse preview() {
        return contextBridgeService.previewDemandBridge();
    }

    @PostMapping("/publish")
    public ContextBridgeReportResponse publish(@AuthenticationPrincipal Jwt jwt) {
        return contextBridgeService.publishApprovedDemandBridge(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/artifacts")
    public List<MekoArtifactSummaryResponse> listArtifacts() {
        return contextBridgeService.listBridgeArtifacts();
    }

    @PostMapping("/expire-stale")
    public ArtifactReconcileReportResponse expireStale() {
        return contextBridgeService.expireStaleBridgeArtifacts();
    }
}
