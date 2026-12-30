package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record FarmerInventoryInsightResponse(
        int windowDays,
        Instant generatedAt,
        InventoryHealthSummary summary,
        List<InventoryAlert> alerts,
        InventoryMovementTrend movementTrend,
        List<ProductInventoryInsight> products
) {
    public enum InventoryHealthStatus {
        OUT_OF_STOCK,
        LOW_STOCK,
        EXPIRING_SOON,
        WATCH,
        HEALTHY
    }

    public enum AlertSeverity {
        CRITICAL,
        WARNING,
        INFO
    }

    public enum AlertType {
        OUT_OF_STOCK,
        LOW_STOCK,
        EXPIRING_SOON,
        HIGH_DEMAND_WATCH
    }

    public record InventoryHealthSummary(
            long totalActiveProducts,
            long healthyCount,
            long lowStockCount,
            long outOfStockCount,
            long expiringSoonCount,
            long watchCount,
            long restockRequiredCount
    ) {
    }

    public record InventoryAlert(
            AlertSeverity severity,
            AlertType type,
            UUID productId,
            String productName,
            BigDecimal actualAvailableQuantity,
            MeasurementUnit unit,
            String message
    ) {
    }

    public record InventoryMovementTrend(
            int totalTransactionsInWindow,
            BigDecimal unitsAddedInWindow,
            BigDecimal unitsSoldInWindow,
            BigDecimal unitsRestoredInWindow,
            BigDecimal netChangeInWindow,
            boolean hasTransactionHistory,
            List<DailyMovementPoint> dailyMovements
    ) {
    }

    public record DailyMovementPoint(
            LocalDate date,
            long transactionCount,
            BigDecimal unitsAdded,
            BigDecimal unitsSold
    ) {
    }

    public record ProductInventoryInsight(
            UUID productId,
            String productName,
            String categoryName,
            MeasurementUnit unit,
            ApprovalStatus approvalStatus,
            BigDecimal actualAvailableQuantity,
            LocalDate expiryDate,
            InventoryHealthStatus healthStatus,
            boolean restockRequired,
            BigDecimal unitsSoldInWindow,
            long orderCountInWindow,
            BigDecimal netTxChangeInWindow,
            long txCountInWindow,
            Instant lastMovementAt,
            boolean sufficientDemandData,
            BigDecimal estimatedDailyDemand,
            Integer estimatedDaysOfStockLeft,
            BigDecimal suggestedRestockQuantity,
            String advisoryReason
    ) {
    }
}
