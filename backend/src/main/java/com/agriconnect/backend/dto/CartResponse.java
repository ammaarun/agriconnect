package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CartResponse(
        UUID cartId,
        List<CartItemResponse> items,
        int itemCount,
        BigDecimal subtotal
) {
}
