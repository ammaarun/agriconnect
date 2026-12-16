package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ComplaintResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ResolveComplaintRequest;
import com.agriconnect.backend.enums.ComplaintStatus;
import com.agriconnect.backend.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the ADMIN role reach /api/admin/** (see SecurityConfig).
@RestController
@RequestMapping("/api/admin/complaints")
public class AdminComplaintController {

    private final ComplaintService complaintService;

    public AdminComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @GetMapping
    public PageResponse<ComplaintResponse> list(
            @RequestParam(required = false) ComplaintStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return complaintService.listAdminComplaints(status, page, size);
    }

    @PatchMapping("/{id}/resolve")
    public ComplaintResponse resolve(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody ResolveComplaintRequest request) {
        return complaintService.resolve(UUID.fromString(jwt.getSubject()), id, request);
    }
}
