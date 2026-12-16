package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;

import java.math.BigDecimal;
import java.util.List;

public record FarmerDashboardResponse(
        ApprovalStatus approvalStatus,
        long totalActiveProducts,
        long approvedProducts,
        long pendingProducts,
        long rejectedProducts,
        long lowStockProducts,
        long outOfStockProducts,
        long totalOrders,
        long pendingOrders,
        long shippedOrders,
        long deliveredOrders,
        long cancelledOrRejectedOrders,
        BigDecimal totalEarnings,
        BigDecimal pendingEarnings,
        long unreadNotifications,
        List<FarmerOrderResponse> recentOrders,
        List<ProductResponse> lowStockProductList
) {
}
