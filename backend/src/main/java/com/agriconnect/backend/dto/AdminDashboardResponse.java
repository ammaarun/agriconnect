package com.agriconnect.backend.dto;

import java.math.BigDecimal;

public record AdminDashboardResponse(
        long totalUsers,
        long totalFarmers,
        long totalConsumers,
        long blockedUsers,
        long pendingFarmers,
        long approvedFarmers,
        long pendingProducts,
        long approvedProducts,
        long activeCategories,
        long totalOrders,
        long placedOrders,
        long completedOrders,
        long cancelledOrders,
        BigDecimal grossRevenue,
        BigDecimal totalRefunded,
        long visibleReviews,
        long openComplaints
) {
}
