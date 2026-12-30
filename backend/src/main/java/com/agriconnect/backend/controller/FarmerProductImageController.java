package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.service.ProductImageService;
import com.agriconnect.backend.util.InMemoryUserRateLimiter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

// Only users with the FARMER role reach /api/farmer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/farmer/products/{productId}/images")
public class FarmerProductImageController {

    private final ProductImageService productImageService;
    private final InMemoryUserRateLimiter rateLimiter;
    private final int imageUploadLimitPerWindow;
    private final long windowSeconds;

    public FarmerProductImageController(ProductImageService productImageService) {
        this(productImageService, null, 20, 60L);
    }

    @Autowired
    public FarmerProductImageController(
            ProductImageService productImageService,
            InMemoryUserRateLimiter rateLimiter,
            @Value("${app.security.rate-limit.image-upload-per-minute:20}") int imageUploadLimitPerWindow,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds) {
        this.productImageService = productImageService;
        this.rateLimiter = rateLimiter;
        this.imageUploadLimitPerWindow = Math.max(1, imageUploadLimitPerWindow);
        this.windowSeconds = Math.max(1L, windowSeconds);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProductImageResponse> upload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID productId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean primary) {
        UUID userId = UUID.fromString(jwt.getSubject());
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(userId, "farmer-image-upload", imageUploadLimitPerWindow, windowSeconds);
        }
        ProductImageResponse response = productImageService.upload(userId, productId, file, primary);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<ProductImageResponse> list(@AuthenticationPrincipal Jwt jwt,
                                           @PathVariable UUID productId) {
        return productImageService.list(UUID.fromString(jwt.getSubject()), productId);
    }

    @PutMapping(value = "/{imageId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProductImageResponse replace(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID productId,
            @PathVariable UUID imageId,
            @RequestParam("file") MultipartFile file) {
        UUID userId = UUID.fromString(jwt.getSubject());
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(userId, "farmer-image-upload", imageUploadLimitPerWindow, windowSeconds);
        }
        return productImageService.replace(userId, productId, imageId, file);
    }

    @PatchMapping("/{imageId}/primary")
    public ProductImageResponse setPrimary(@AuthenticationPrincipal Jwt jwt,
                                           @PathVariable UUID productId,
                                           @PathVariable UUID imageId) {
        return productImageService.setPrimary(UUID.fromString(jwt.getSubject()), productId, imageId);
    }

    @DeleteMapping("/{imageId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt,
                                       @PathVariable UUID productId,
                                       @PathVariable UUID imageId) {
        productImageService.delete(UUID.fromString(jwt.getSubject()), productId, imageId);
        return ResponseEntity.noContent().build();
    }
}
