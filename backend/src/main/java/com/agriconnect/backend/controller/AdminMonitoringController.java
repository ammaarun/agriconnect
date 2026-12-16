package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AdminUserResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.UpdateUserStatusRequest;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.service.AdminMonitoringService;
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
@RequestMapping("/api/admin")
public class AdminMonitoringController {

    private final AdminMonitoringService adminMonitoringService;

    public AdminMonitoringController(AdminMonitoringService adminMonitoringService) {
        this.adminMonitoringService = adminMonitoringService;
    }

    @GetMapping("/users")
    public PageResponse<AdminUserResponse> listUsers(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminMonitoringService.listUsers(role, status, page, size);
    }

    @PatchMapping("/users/{id}/status")
    public AdminUserResponse updateUserStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return adminMonitoringService.updateUserStatus(id, request.status());
    }

    @GetMapping("/orders")
    public PageResponse<OrderSummaryResponse> listOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminMonitoringService.listOrders(status, page, size);
    }

    @GetMapping("/payments")
    public PageResponse<PaymentResponse> listPayments(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminMonitoringService.listPayments(status, page, size);
    }
}
