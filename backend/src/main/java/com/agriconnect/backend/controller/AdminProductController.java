package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.dto.RejectProductRequest;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.service.AdminProductService;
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
@RequestMapping("/api/admin/products")
public class AdminProductController {

    private final AdminProductService adminProductService;

    public AdminProductController(AdminProductService adminProductService) {
        this.adminProductService = adminProductService;
    }

    @GetMapping
    public PageResponse<ProductResponse> list(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return adminProductService.list(status, active, page, size, sortBy, sortDir);
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable UUID id) {
        return adminProductService.get(id);
    }

    @PatchMapping("/{id}/approve")
    public ProductResponse approve(@PathVariable UUID id,
                                   @RequestParam(defaultValue = "false") boolean organicVerified) {
        return adminProductService.approve(id, organicVerified);
    }

    @PatchMapping("/{id}/reject")
    public ProductResponse reject(@PathVariable UUID id,
                                  @Valid @RequestBody RejectProductRequest request) {
        return adminProductService.reject(id, request.reason());
    }
}
