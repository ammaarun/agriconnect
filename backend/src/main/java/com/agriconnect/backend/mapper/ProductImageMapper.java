package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.entity.ProductImage;
import org.springframework.stereotype.Component;

@Component
public class ProductImageMapper {

    public ProductImageResponse toResponse(ProductImage image) {
        return new ProductImageResponse(
                image.getId(),
                image.getProduct().getId(),
                image.getImageUrl(),
                image.isPrimaryImage(),
                image.getSortOrder(),
                image.getCreatedAt(),
                image.getStorageProvider());
    }
}
