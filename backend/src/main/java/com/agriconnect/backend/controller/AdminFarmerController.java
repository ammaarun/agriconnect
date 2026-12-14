package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.RejectFarmerRequest;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.service.AdminFarmerService;
import jakarta.validation.Valid;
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
@RequestMapping("/api/admin/farmers")
public class AdminFarmerController {

    private final AdminFarmerService adminFarmerService;

    public AdminFarmerController(AdminFarmerService adminFarmerService) {
        this.adminFarmerService = adminFarmerService;
    }

    @GetMapping
    public PageResponse<FarmerProfileResponse> list(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminFarmerService.list(status, page, size);
    }

    @GetMapping("/{id}")
    public FarmerProfileResponse get(@PathVariable UUID id) {
        return adminFarmerService.get(id);
    }

    @PatchMapping("/{id}/approve")
    public FarmerProfileResponse approve(@PathVariable UUID id) {
        return adminFarmerService.approve(id);
    }

    @PatchMapping("/{id}/reject")
    public FarmerProfileResponse reject(@PathVariable UUID id,
                                        @Valid @RequestBody RejectFarmerRequest request) {
        return adminFarmerService.reject(id, request.reason());
    }
}