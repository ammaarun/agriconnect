package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.CartItemResponse;
import com.agriconnect.backend.dto.CartResponse;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.StockStatus;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class CartMapper {

    public CartResponse toResponse(Cart cart, List<CartItem> items, Map<UUID, String> primaryImages) {
        List<CartItemResponse> itemResponses = items.stream()
                .map(item -> toItemResponse(item, primaryImages.get(item.getProduct().getId())))
                .toList();

        BigDecimal subtotal = itemResponses.stream()
                .map(CartItemResponse::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        return new CartResponse(cart.getId(), itemResponses, itemResponses.size(), subtotal);
    }

    private CartItemResponse toItemResponse(CartItem item, String primaryImageUrl) {
        Product product = item.getProduct();
        BigDecimal lineTotal = product.getPrice()
                .multiply(item.getQuantity())
                .setScale(2, RoundingMode.HALF_UP);

        boolean availableForPurchase = ProductPolicy.isPubliclyAvailable(product)
                && product.getAvailableQuantity().compareTo(item.getQuantity()) >= 0;

        return new CartItemResponse(
                item.getId(),
                product.getId(),
                product.getName(),
                product.getUnit(),
                product.getPrice(),
                item.getQuantity(),
                lineTotal,
                product.getAvailableQuantity(),
                StockStatus.fromQuantity(product.getAvailableQuantity()),
                availableForPurchase,
                primaryImageUrl,
                product.getFarmer().getId(),
                product.getFarmer().getFarmName());
    }
}
