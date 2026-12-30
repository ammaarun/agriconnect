package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FarmerSalesAnalyticsResponse(
        int windowDays,
        Instant generatedAt,
        SalesTotals totals,
        TrendAssessment trendAssessment,
        List<SalesPeriodSummary> dailySummaries,
        List<SalesPeriodSummary> weeklySummaries,
        List<SalesPeriodSummary> monthlySummaries,
        List<ProductSalesComparison> bestSellingProducts,
        List<SlowMovingProductInsight> slowMovingProducts,
        List<ProductSalesComparison> productComparisons
) {
    public enum PerformanceTier {
        TOP_PERFORMER,
        STEADY,
        SLOW_MOVING,
        NO_ORDERS
    }

    public enum TrendDirection {
        UP,
        DOWN,
        STEADY,
        INSUFFICIENT_DATA
    }

    public record SalesTotals(
            long qualifyingOrderCount,
            long completedOrderCount,
            long verifiedPaidOrderCount,
            long excludedCancelledOrRejectedCount,
            long failedPaymentOrderCount,
            BigDecimal verifiedCompletedRevenue,
            BigDecimal totalVerifiedPaidRevenue,
            BigDecimal pendingSettlementRevenue,
            BigDecimal refundedAmount,
            BigDecimal averageVerifiedOrderValue
    ) {
    }

    public record TrendAssessment(
            boolean sufficientHistoricalData,
            TrendDirection revenueTrendDirection,
            TrendDirection orderTrendDirection,
            String explanation
    ) {
    }

    public record SalesPeriodSummary(
            String periodKey,
            String label,
            long orderCount,
            long completedOrderCount,
            long verifiedPaidOrderCount,
            BigDecimal unitsSold,
            BigDecimal verifiedCompletedRevenue,
            BigDecimal verifiedPaidRevenue,
            BigDecimal pendingSettlementRevenue
    ) {
    }

    public record ProductSalesComparison(
            UUID productId,
            String productName,
            String categoryName,
            MeasurementUnit unit,
            ApprovalStatus approvalStatus,
            BigDecimal availableQuantity,
            long qualifyingOrderCount,
            long cancelledOrRejectedCount,
            BigDecimal unitsSold,
            BigDecimal verifiedPaidRevenue,
            BigDecimal pendingSettlementRevenue,
            BigDecimal revenueSharePct,
            PerformanceTier performanceTier
    ) {
    }

    public record SlowMovingProductInsight(
            UUID productId,
            String productName,
            String categoryName,
            MeasurementUnit unit,
            ApprovalStatus approvalStatus,
            BigDecimal availableQuantity,
            long qualifyingOrderCountInWindow,
            BigDecimal unitsSoldInWindow,
            Instant listedAt,
            String reason
    ) {
    }
}
