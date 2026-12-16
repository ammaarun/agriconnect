package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.FarmerOrderResponse;
import com.agriconnect.backend.dto.OrderItemResponse;
import com.agriconnect.backend.dto.OrderResponse;
import com.agriconnect.backend.dto.OrderStatusHistoryResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.OrderTrackingResponse;
import com.agriconnect.backend.dto.ShipmentTrackingResponse;
import com.agriconnect.backend.dto.ShippingAddressSnapshot;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerOrderStatusHistory;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class OrderMapper {

    public OrderSummaryResponse toSummary(Order order, int shipmentCount) {
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getSubtotal(),
                order.getDeliveryCharge(),
                order.getTotalAmount(),
                shipmentCount,
                order.getCreatedAt());
    }

    public OrderResponse toOrderResponse(Order order,
                                         List<FarmerOrder> farmerOrders,
                                         Map<UUID, List<FarmerOrderStatusHistory>> historyByFarmerOrder) {
        ShippingAddressSnapshot shipping = toShippingSnapshot(order);
        List<FarmerOrderResponse> shipments = farmerOrders.stream()
                .map(fo -> toFarmerOrderResponse(
                        fo,
                        shipping,
                        historyByFarmerOrder.getOrDefault(fo.getId(), List.of())))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getSubtotal(),
                order.getDeliveryCharge(),
                order.getTotalAmount(),
                shipping,
                shipments,
                order.getIdempotencyKey(),
                order.getCancellationReason(),
                order.getCancelledAt(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }

    public FarmerOrderResponse toFarmerOrderResponse(FarmerOrder farmerOrder,
                                                     List<FarmerOrderStatusHistory> history) {
        return toFarmerOrderResponse(farmerOrder, toShippingSnapshot(farmerOrder.getOrder()), history);
    }

    public OrderTrackingResponse toTrackingResponse(Order order,
                                                    List<FarmerOrder> farmerOrders,
                                                    Map<UUID, List<FarmerOrderStatusHistory>> historyByFarmerOrder) {
        ShippingAddressSnapshot shipping = toShippingSnapshot(order);
        List<ShipmentTrackingResponse> shipments = farmerOrders.stream()
                .map(fo -> new ShipmentTrackingResponse(
                        fo.getId(),
                        fo.getFarmer().getId(),
                        fo.getFarmer().getFarmName(),
                        fo.getStatus(),
                        fo.getStatusReason(),
                        fo.getDeliveredAt(),
                        fo.getTotalAmount(),
                        fo.getItems().stream().map(this::toItemResponse).toList(),
                        toHistoryResponses(historyByFarmerOrder.getOrDefault(fo.getId(), List.of()))))
                .toList();

        return new OrderTrackingResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getTotalAmount(),
                shipping,
                order.getCreatedAt(),
                order.getCancelledAt(),
                order.getCancellationReason(),
                shipments);
    }

    private FarmerOrderResponse toFarmerOrderResponse(FarmerOrder fo,
                                                      ShippingAddressSnapshot shipping,
                                                      List<FarmerOrderStatusHistory> history) {
        List<OrderItemResponse> itemResponses = fo.getItems().stream()
                .map(this::toItemResponse)
                .toList();

        List<OrderStatusHistoryResponse> historyResponses = toHistoryResponses(history);

        return new FarmerOrderResponse(
                fo.getId(),
                fo.getOrder().getId(),
                fo.getOrder().getOrderNumber(),
                fo.getFarmer().getId(),
                fo.getFarmer().getFarmName(),
                fo.getOrder().getUser().getFullName(),
                fo.getStatus(),
                fo.getSubtotal(),
                fo.getDeliveryCharge(),
                fo.getTotalAmount(),
                fo.getStatusReason(),
                fo.getDeliveredAt(),
                shipping,
                itemResponses,
                historyResponses,
                fo.getCreatedAt(),
                fo.getUpdatedAt());
    }

    private List<OrderStatusHistoryResponse> toHistoryResponses(List<FarmerOrderStatusHistory> history) {
        return history.stream()
                .map(h -> new OrderStatusHistoryResponse(
                        h.getId(),
                        h.getStatus(),
                        h.getChangedBy() != null ? h.getChangedBy().getFullName() : "System",
                        h.getNote(),
                        h.getCreatedAt()))
                .toList();
    }

    private OrderItemResponse toItemResponse(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getProduct().getId(),
                item.getProductName(),
                item.getUnit(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal());
    }

    private ShippingAddressSnapshot toShippingSnapshot(Order order) {
        return new ShippingAddressSnapshot(
                order.getShippingName(),
                order.getShippingPhone(),
                order.getShippingAddressLine1(),
                order.getShippingAddressLine2(),
                order.getShippingCity(),
                order.getShippingDistrict(),
                order.getShippingState(),
                order.getShippingPincode());
    }
}
