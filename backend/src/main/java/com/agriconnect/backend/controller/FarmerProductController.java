package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AdjustStockRequest;
import com.agriconnect.backend.dto.CreateProductRequest;
import com.agriconnect.backend.dto.InventoryTransactionResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.dto.UpdateProductRequest;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.service.FarmerProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the FARMER role reach /api/farmer/** (see SecurityConfig).
// The farmer is identified from the JWT subject, never from a request parameter.
@RestController
@RequestMapping("/api/farmer/products")
public class FarmerProductController {

    private final FarmerProductService farmerProductService;

    public FarmerProductController(FarmerProductService farmerProductService) {
        this.farmerProductService = farmerProductService;
    }

    @PostMapping
    public ResponseEntity<ProductResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody CreateProductRequest request) {
        ProductResponse created = farmerProductService.create(UUID.fromString(jwt.getSubject()), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public PageResponse<ProductResponse> listMyProducts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return farmerProductService.listMyProducts(
                UUID.fromString(jwt.getSubject()), status, active, page, size, sortBy, sortDir);
    }

    @GetMapping("/{id}")
    public ProductResponse getMyProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return farmerProductService.getMyProduct(UUID.fromString(jwt.getSubject()), id);
    }

    @PutMapping("/{id}")
    public ProductResponse update(@AuthenticationPrincipal Jwt jwt,
                                  @PathVariable UUID id,
                                  @Valid @RequestBody UpdateProductRequest request) {
        return farmerProductService.update(UUID.fromString(jwt.getSubject()), id, request);
    }

    @DeleteMapping("/{id}")
    public ProductResponse softDelete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return farmerProductService.softDelete(UUID.fromString(jwt.getSubject()), id);
    }

    @PatchMapping("/{id}/stock")
    public ProductResponse adjustStock(@AuthenticationPrincipal Jwt jwt,
                                       @PathVariable UUID id,
                                       @Valid @RequestBody AdjustStockRequest request) {
        return farmerProductService.adjustStock(UUID.fromString(jwt.getSubject()), id, request);
    }

    @GetMapping("/{id}/inventory")
    public PageResponse<InventoryTransactionResponse> listInventoryHistory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return farmerProductService.listInventoryHistory(
                UUID.fromString(jwt.getSubject()), id, page, size);
    }
}
