package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CheckoutFarmerGroupResponse(
        UUID farmerId,
        String farmName,
        List<CheckoutItemResponse> items,
        BigDecimal subtotal,
        BigDecimal deliveryCharge,
        BigDecimal totalAmount
) {
}
