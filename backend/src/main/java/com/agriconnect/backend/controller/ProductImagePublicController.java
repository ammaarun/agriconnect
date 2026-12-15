package com.agriconnect.backend.controller;

import com.agriconnect.backend.service.FileStorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

// Public read-only serving for uploaded product images (filename validated strictly in FileStorageService).
@RestController
@RequestMapping("/api/product-images")
public class ProductImagePublicController {

    private final FileStorageService fileStorageService;

    public ProductImagePublicController(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @GetMapping("/{filename}")
    public ResponseEntity<Resource> serveImage(@PathVariable String filename) {
        FileStorageService.StoredImage stored = fileStorageService.loadProductImage(filename);
        return ResponseEntity.ok()
                .contentType(stored.mediaType())
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
                .body(stored.resource());
    }
}
