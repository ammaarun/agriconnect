package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.dto.PublicCategoryInfo;
import com.agriconnect.backend.dto.PublicFarmerInfo;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.StockStatus;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PublicProductMapper {

    public PublicProductSummaryResponse toSummary(Product product, String primaryImageUrl) {
        FarmerProfile farmer = product.getFarmer();
        Category category = product.getCategory();
        return new PublicProductSummaryResponse(
                product.getId(),
                product.getName(),
                product.getPrice(),
                product.getUnit(),
                product.getAvailableQuantity(),
                StockStatus.fromQuantity(product.getAvailableQuantity()),
                product.getFarmingType(),
                product.isOrganicVerified(),
                product.getLocation(),
                primaryImageUrl,
                category.getId(),
                category.getName(),
                category.getSlug(),
                farmer.getId(),
                farmer.getFarmName(),
                farmer.getCity(),
                farmer.getState(),
                product.getCreatedAt());
    }

    public PublicProductDetailResponse toDetail(Product product, List<ProductImageResponse> images) {
        FarmerProfile farmer = product.getFarmer();
        Category category = product.getCategory();
        return new PublicProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getUnit(),
                product.getAvailableQuantity(),
                StockStatus.fromQuantity(product.getAvailableQuantity()),
                product.getHarvestDate(),
                product.getExpiryDate(),
                product.getFarmingType(),
                product.isOrganicVerified(),
                product.getLocation(),
                new PublicCategoryInfo(category.getId(), category.getName(), category.getSlug()),
                new PublicFarmerInfo(
                        farmer.getId(),
                        farmer.getFarmName(),
                        farmer.getFarmDescription(),
                        farmer.getUser().getFullName(),
                        farmer.getCity(),
                        farmer.getDistrict(),
                        farmer.getState()),
                images,
                product.getCreatedAt());
    }
}
