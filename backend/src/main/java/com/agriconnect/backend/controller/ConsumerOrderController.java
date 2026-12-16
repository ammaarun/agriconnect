package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CancelOrderRequest;
import com.agriconnect.backend.dto.CreateOrderRequest;
import com.agriconnect.backend.dto.OrderCancellationResponse;
import com.agriconnect.backend.dto.OrderResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.OrderTrackingResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.service.ConsumerOrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/orders")
public class ConsumerOrderController {

    private final ConsumerOrderService consumerOrderService;

    public ConsumerOrderController(ConsumerOrderService consumerOrderService) {
        this.consumerOrderService = consumerOrderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> placeOrder(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        ConsumerOrderService.PlaceOrderResult result = consumerOrderService.placeOrder(
                UUID.fromString(jwt.getSubject()), request, idempotencyKey);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.order());
    }

    @GetMapping
    public PageResponse<OrderSummaryResponse> listMyOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return consumerOrderService.listMyOrders(
                UUID.fromString(jwt.getSubject()), status, page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse getMyOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return consumerOrderService.getMyOrder(UUID.fromString(jwt.getSubject()), id);
    }

    @GetMapping("/{id}/tracking")
    public OrderTrackingResponse trackOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return consumerOrderService.trackOrder(UUID.fromString(jwt.getSubject()), id);
    }

    @PostMapping("/{id}/cancel")
    public OrderCancellationResponse cancelOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody CancelOrderRequest request) {
        return consumerOrderService.cancelOrder(UUID.fromString(jwt.getSubject()), id, request);
    }
}
