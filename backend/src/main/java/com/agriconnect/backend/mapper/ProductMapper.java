package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import org.springframework.stereotype.Component;

@Component
public class ProductMapper {

    public ProductResponse toResponse(Product product) {
        FarmerProfile farmer = product.getFarmer();
        Category category = product.getCategory();
        return new ProductResponse(
                product.getId(),
                farmer.getId(),
                farmer.getFarmName(),
                farmer.getUser().getFullName(),
                category.getId(),
                category.getName(),
                category.getSlug(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getUnit(),
                product.getAvailableQuantity(),
                product.getHarvestDate(),
                product.getExpiryDate(),
                product.getFarmingType(),
                product.isOrganicVerified(),
                product.getLocation(),
                product.getApprovalStatus(),
                product.getRejectionReason(),
                product.isActive(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }
}
