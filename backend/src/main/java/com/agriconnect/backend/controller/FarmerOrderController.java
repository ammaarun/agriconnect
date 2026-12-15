package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.FarmerOrderResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.UpdateFarmerOrderStatusRequest;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.service.FarmerOrderService;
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

// Only users with the FARMER role reach /api/farmer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/farmer/orders")
public class FarmerOrderController {

    private final FarmerOrderService farmerOrderService;

    public FarmerOrderController(FarmerOrderService farmerOrderService) {
        this.farmerOrderService = farmerOrderService;
    }

    @GetMapping
    public PageResponse<FarmerOrderResponse> listMyOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) FarmerOrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return farmerOrderService.listMyOrders(
                UUID.fromString(jwt.getSubject()), status, page, size, sortBy, sortDir);
    }

    @GetMapping("/{id}")
    public FarmerOrderResponse getMyOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return farmerOrderService.getMyOrder(UUID.fromString(jwt.getSubject()), id);
    }

    @PatchMapping("/{id}/status")
    public FarmerOrderResponse updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateFarmerOrderStatusRequest request) {
        return farmerOrderService.updateStatus(UUID.fromString(jwt.getSubject()), id, request);
    }
}
