package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.PaymentMethod;

import java.math.BigDecimal;
import java.util.List;

public record CheckoutPreviewResponse(
        AddressResponse deliveryAddress,
        PaymentMethod paymentMethod,
        List<CheckoutFarmerGroupResponse> farmerShipments,
        BigDecimal subtotal,
        BigDecimal deliveryCharge,
        BigDecimal totalAmount,
        String suggestedIdempotencyKey
) {
}
