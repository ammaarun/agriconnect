package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record ConsumerDashboardResponse(
        long totalOrders,
        long activeOrders,
        long completedOrders,
        long cancelledOrders,
        BigDecimal totalSpent,
        long cartItemCount,
        long wishlistItemCount,
        long savedAddressCount,
        long openComplaints,
        long unreadNotifications,
        List<OrderSummaryResponse> recentOrders
) {
}
