package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record FarmerIntelligenceOverviewResponse(
        ApprovalStatus approvalStatus,
        String farmName,
        Instant generatedAt,
        InventorySummary inventory,
        OrderSummary orders,
        RevenueSummary revenue,
        List<BestProductSummary> bestPerformingProducts,
        List<DailyTrendPoint> recentSalesTrends,
        boolean hasSalesHistory,
        boolean hasVerifiedPayments
) {
    public record InventorySummary(
            long totalProductsListed,
            long approvedProducts,
            long pendingProducts,
            long rejectedProducts,
            BigDecimal totalAvailableUnits,
            long inStockProducts,
            long lowStockProducts,
            long outOfStockProducts,
            long expiringSoonProducts
    ) {
    }

    public record OrderSummary(
            long totalOrders,
            long pendingOrders,
            long inTransitOrders,
            long completedOrders,
            long cancelledOrRejectedOrders
    ) {
    }

    public record RevenueSummary(
            BigDecimal verifiedCompletedRevenue,
            BigDecimal verifiedInProgressRevenue,
            BigDecimal totalVerifiedPaidRevenue,
            BigDecimal pendingSettlementRevenue,
            BigDecimal refundedAmount,
            long verifiedPaidOrderCount
    ) {
    }

    public record BestProductSummary(
            UUID productId,
            String productName,
            MeasurementUnit unit,
            BigDecimal availableQuantity,
            ApprovalStatus approvalStatus,
            long orderCount,
            BigDecimal unitsSold,
            BigDecimal verifiedPaidRevenue,
            BigDecimal totalBookedRevenue
    ) {
    }

    public record DailyTrendPoint(
            LocalDate date,
            long orderCount,
            BigDecimal verifiedPaidRevenue,
            BigDecimal pendingSettlementRevenue,
            BigDecimal unitsSold
    ) {
    }
}
