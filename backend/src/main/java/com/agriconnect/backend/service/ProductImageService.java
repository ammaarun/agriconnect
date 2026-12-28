package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ProductImageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface ProductImageService {

    ProductImageResponse upload(UUID userId, UUID productId, MultipartFile file, boolean primary);

    ProductImageResponse replace(UUID userId, UUID productId, UUID imageId, MultipartFile file);

    List<ProductImageResponse> list(UUID userId, UUID productId);

    ProductImageResponse setPrimary(UUID userId, UUID productId, UUID imageId);

    void delete(UUID userId, UUID productId, UUID imageId);
}
