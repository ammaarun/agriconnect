package com.agriconnect.backend.util;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.repository.ProductImageRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public final class ProductPolicy {

    private ProductPolicy() {
    }

    public static boolean isPubliclyAvailable(Product product) {
        return product.getApprovalStatus() == ApprovalStatus.APPROVED
                && product.isActive()
                && product.getCategory().isActive()
                && product.getFarmer().getApprovalStatus() == ApprovalStatus.APPROVED
                && product.getFarmer().getUser().getStatus() == AccountStatus.ACTIVE;
    }

    public static Map<UUID, String> loadPrimaryImageUrls(ProductImageRepository imageRepository,
                                                         List<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return imageRepository.findByProductIdInAndPrimaryImageTrue(productIds).stream()
                .collect(Collectors.toMap(
                        img -> img.getProduct().getId(),
                        ProductImage::getImageUrl,
                        (first, second) -> first));
    }
}
