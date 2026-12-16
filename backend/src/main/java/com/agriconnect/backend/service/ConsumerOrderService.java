package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CancelOrderRequest;
import com.agriconnect.backend.dto.CreateOrderRequest;
import com.agriconnect.backend.dto.OrderCancellationResponse;
import com.agriconnect.backend.dto.OrderResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.OrderTrackingResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.enums.OrderStatus;

import java.util.UUID;

public interface ConsumerOrderService {

    record PlaceOrderResult(OrderResponse order, boolean created) {
    }

    PlaceOrderResult placeOrder(UUID userId, CreateOrderRequest request, String idempotencyKey);

    PageResponse<OrderSummaryResponse> listMyOrders(UUID userId, OrderStatus status, int page, int size);

    OrderResponse getMyOrder(UUID userId, UUID orderId);

    OrderTrackingResponse trackOrder(UUID userId, UUID orderId);

    OrderCancellationResponse cancelOrder(UUID userId, UUID orderId, CancelOrderRequest request);
}
