package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ComplaintResponse;
import com.agriconnect.backend.dto.CreateComplaintRequest;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/complaints")
public class ConsumerComplaintController {

    private final ComplaintService complaintService;

    public ConsumerComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @PostMapping
    public ResponseEntity<ComplaintResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateComplaintRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(complaintService.create(UUID.fromString(jwt.getSubject()), request));
    }

    @GetMapping
    public PageResponse<ComplaintResponse> listMyComplaints(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return complaintService.listMyComplaints(UUID.fromString(jwt.getSubject()), page, size);
    }
}
