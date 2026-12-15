package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.WishlistItemResponse;
import com.agriconnect.backend.dto.WishlistResponse;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.Wishlist;
import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.enums.StockStatus;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class WishlistMapper {

    public WishlistResponse toResponse(Wishlist wishlist, List<WishlistItem> items,
                                       Map<UUID, String> primaryImages) {
        List<WishlistItemResponse> itemResponses = items.stream()
                .map(item -> toItemResponse(item, primaryImages.get(item.getProduct().getId())))
                .toList();

        return new WishlistResponse(wishlist.getId(), itemResponses, itemResponses.size());
    }

    private WishlistItemResponse toItemResponse(WishlistItem item, String primaryImageUrl) {
        Product product = item.getProduct();
        boolean availableForPurchase = ProductPolicy.isPubliclyAvailable(product)
                && product.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0;

        return new WishlistItemResponse(
                item.getId(),
                product.getId(),
                product.getName(),
                product.getPrice(),
                product.getUnit(),
                StockStatus.fromQuantity(product.getAvailableQuantity()),
                availableForPurchase,
                primaryImageUrl,
                product.getFarmer().getId(),
                product.getFarmer().getFarmName(),
                item.getCreatedAt());
    }
}
