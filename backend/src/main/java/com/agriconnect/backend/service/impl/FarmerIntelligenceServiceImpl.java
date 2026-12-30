package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.BestProductSummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.DailyTrendPoint;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.InventorySummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.OrderSummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.RevenueSummary;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.AlertSeverity;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.AlertType;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.DailyMovementPoint;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryAlert;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryHealthStatus;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryHealthSummary;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryMovementTrend;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.ProductInventoryInsight;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.PerformanceTier;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.ProductSalesComparison;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.SalesPeriodSummary;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.SalesTotals;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.SlowMovingProductInsight;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.TrendAssessment;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.TrendDirection;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.RefundStatus;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository.FarmerOrderAnalyticsRow;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository.FarmerInventoryTxRow;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.OrderItemRepository.FarmerOrderUnitsRow;
import com.agriconnect.backend.repository.OrderItemRepository.FarmerProductPerformanceRow;
import com.agriconnect.backend.repository.OrderItemRepository.ProductDemandWindowRow;
import com.agriconnect.backend.repository.OrderItemRepository.ProductSalesWindowRow;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.repository.RefundRepository.FarmerRefundRow;
import com.agriconnect.backend.service.FarmerIntelligenceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Computes real, farmer-isolated inventory, order, verified-payment revenue,
 * top-product performance, and recent sales trends.
 */
@Service
public class FarmerIntelligenceServiceImpl implements FarmerIntelligenceService {

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("5");
    private static final int EXPIRY_SOON_DAYS = 7;
    private static final int TREND_DAYS = 14;
    private static final int TOP_PRODUCTS_LIMIT = 5;
    private static final int MIN_WINDOW_DAYS = 7;
    private static final int MAX_WINDOW_DAYS = 90;
    private static final int TARGET_STOCK_COVER_DAYS = 14;
    private static final int WATCH_DAYS_OF_COVER_THRESHOLD = 7;
    private static final long MIN_ORDERS_FOR_DEMAND_ESTIMATE = 2L;
    private static final int SALES_WEEKLY_BUCKETS = 8;
    private static final int SALES_MONTHLY_BUCKETS = 6;
    private static final long MIN_ORDERS_FOR_SALES_TREND = 4L;
    private static final DateTimeFormatter SHORT_DAY_FMT = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_LABEL_FMT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private static final Set<FarmerOrderStatus> PENDING_ORDER_STATUSES = EnumSet.of(
            FarmerOrderStatus.PLACED,
            FarmerOrderStatus.CONFIRMED,
            FarmerOrderStatus.PROCESSING,
            FarmerOrderStatus.PACKED
    );
    private static final Set<FarmerOrderStatus> IN_TRANSIT_ORDER_STATUSES = EnumSet.of(
            FarmerOrderStatus.SHIPPED,
            FarmerOrderStatus.OUT_FOR_DELIVERY
    );
    private static final Set<FarmerOrderStatus> EXCLUDED_REVENUE_STATUSES = EnumSet.of(
            FarmerOrderStatus.REJECTED,
            FarmerOrderStatus.CANCELLED,
            FarmerOrderStatus.RETURNED
    );
    private static final List<RefundStatus> EFFECTIVE_REFUND_STATUSES = List.of(
            RefundStatus.PENDING,
            RefundStatus.PROCESSED
    );

    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductRepository productRepository;
    private final FarmerOrderRepository farmerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final RefundRepository refundRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final PaymentRepository paymentRepository;
    private final Clock clock;

    @Autowired
    public FarmerIntelligenceServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            FarmerOrderRepository farmerOrderRepository,
            OrderItemRepository orderItemRepository,
            RefundRepository refundRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            PaymentRepository paymentRepository) {
        this(
                farmerProfileRepository,
                productRepository,
                farmerOrderRepository,
                orderItemRepository,
                refundRepository,
                inventoryTransactionRepository,
                paymentRepository,
                Clock.systemUTC());
    }

    public FarmerIntelligenceServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            FarmerOrderRepository farmerOrderRepository,
            OrderItemRepository orderItemRepository,
            RefundRepository refundRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            Clock clock) {
        this(
                farmerProfileRepository,
                productRepository,
                farmerOrderRepository,
                orderItemRepository,
                refundRepository,
                inventoryTransactionRepository,
                null,
                clock);
    }

    public FarmerIntelligenceServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            FarmerOrderRepository farmerOrderRepository,
            OrderItemRepository orderItemRepository,
            RefundRepository refundRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            PaymentRepository paymentRepository,
            Clock clock) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.productRepository = productRepository;
        this.farmerOrderRepository = farmerOrderRepository;
        this.orderItemRepository = orderItemRepository;
        this.refundRepository = refundRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.paymentRepository = paymentRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerIntelligenceOverviewResponse getOverview(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UUID farmerId = farmer.getId();
        Instant now = Instant.now(clock);
        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);

        InventorySummary inventory = loadInventorySummary(farmerId, todayUtc);

        List<FarmerOrderAnalyticsRow> orderRows = farmerOrderRepository.findAnalyticsRowsByFarmerId(
                farmerId, PaymentStatus.SUCCESS);
        List<FarmerRefundRow> refundRows = orderRows.isEmpty()
                ? List.of()
                : refundRepository.findRefundRowsForFarmer(farmerId, EFFECTIVE_REFUND_STATUSES);

        OrderSummary orders = summarizeOrders(orderRows);
        RevenueSummary revenue = summarizeRevenue(orderRows, refundRows);

        List<BestProductSummary> bestProducts = loadBestPerformingProducts(farmerId);
        List<DailyTrendPoint> trends = buildRecentSalesTrends(farmerId, orderRows, refundRows, todayUtc);

        boolean hasSalesHistory = trends.stream().anyMatch(pt -> pt.orderCount() > 0) || orders.totalOrders() > 0;
        boolean hasVerifiedPayments = revenue.verifiedPaidOrderCount() > 0;

        return new FarmerIntelligenceOverviewResponse(
                farmer.getApprovalStatus(),
                farmer.getFarmName(),
                now,
                inventory,
                orders,
                revenue,
                bestProducts,
                trends,
                hasSalesHistory,
                hasVerifiedPayments
        );
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerInventoryInsightResponse getInventoryInsights(UUID farmerUserId, int windowDays) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UUID farmerId = farmer.getId();

        int safeWindowDays = Math.min(Math.max(windowDays, MIN_WINDOW_DAYS), MAX_WINDOW_DAYS);
        Instant now = Instant.now(clock);
        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Instant sinceInstant = todayUtc.minusDays(safeWindowDays - 1L).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<Product> activeProducts = productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(
                farmerId);

        Map<UUID, ProductDemandWindowRow> demandByProduct = new HashMap<>();
        if (!activeProducts.isEmpty()) {
            for (ProductDemandWindowRow row : orderItemRepository.summarizeProductDemandSince(
                    farmerId, sinceInstant, OrderStatus.CANCELLED, EXCLUDED_REVENUE_STATUSES)) {
                demandByProduct.put(row.getProductId(), row);
            }
        }

        List<FarmerInventoryTxRow> txRows = activeProducts.isEmpty()
                ? List.of()
                : inventoryTransactionRepository.findFarmerTransactionsSince(farmerId, sinceInstant);

        InventoryMovementTrend movementTrend = buildInventoryMovementTrend(txRows, todayUtc, safeWindowDays);
        Map<UUID, ProductTxSummary> txByProduct = groupTransactionsByProduct(txRows);

        List<InventoryAlert> alerts = new ArrayList<>();
        List<ProductInventoryInsight> insights = new ArrayList<>(activeProducts.size());

        long healthyCount = 0;
        long lowStockCount = 0;
        long outOfStockCount = 0;
        long expiringSoonCount = 0;
        long watchCount = 0;
        long restockRequiredCount = 0;

        for (Product product : activeProducts) {
            ProductInventoryInsight item = buildProductInventoryInsight(
                    product,
                    demandByProduct.get(product.getId()),
                    txByProduct.get(product.getId()),
                    todayUtc,
                    safeWindowDays,
                    alerts);
            insights.add(item);

            switch (item.healthStatus()) {
                case OUT_OF_STOCK -> outOfStockCount++;
                case LOW_STOCK -> lowStockCount++;
                case EXPIRING_SOON -> expiringSoonCount++;
                case WATCH -> watchCount++;
                case HEALTHY -> healthyCount++;
            }
            if (item.restockRequired()) {
                restockRequiredCount++;
            }
        }

        insights.sort(Comparator
                .comparingInt((ProductInventoryInsight p) -> healthUrgencyRank(p.healthStatus()))
                .thenComparing(ProductInventoryInsight::actualAvailableQuantity)
                .thenComparing(ProductInventoryInsight::productName, String.CASE_INSENSITIVE_ORDER));

        alerts.sort(Comparator
                .comparingInt((InventoryAlert a) -> severityRank(a.severity()))
                .thenComparing(InventoryAlert::actualAvailableQuantity));

        return new FarmerInventoryInsightResponse(
                safeWindowDays,
                now,
                new InventoryHealthSummary(
                        activeProducts.size(),
                        healthyCount,
                        lowStockCount,
                        outOfStockCount,
                        expiringSoonCount,
                        watchCount,
                        restockRequiredCount),
                alerts,
                movementTrend,
                insights
        );
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerSalesAnalyticsResponse getSalesAnalytics(UUID farmerUserId, int windowDays) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UUID farmerId = farmer.getId();

        int safeWindowDays = Math.min(Math.max(windowDays, MIN_WINDOW_DAYS), MAX_WINDOW_DAYS);
        Instant now = Instant.now(clock);
        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Instant windowSince = todayUtc.minusDays(safeWindowDays - 1L).atStartOfDay(ZoneOffset.UTC).toInstant();
        LocalDate oldestMonthStart = YearMonth.from(todayUtc).minusMonths(SALES_MONTHLY_BUCKETS - 1L).atDay(1);
        LocalDate oldestDailyStart = todayUtc.minusDays(TREND_DAYS - 1L);
        LocalDate oldestOverall = oldestMonthStart.isBefore(oldestDailyStart) ? oldestMonthStart : oldestDailyStart;
        Instant unitsSince = oldestOverall.atStartOfDay(ZoneOffset.UTC).toInstant();

        List<FarmerOrderAnalyticsRow> orderRows = farmerOrderRepository.findAnalyticsRowsByFarmerId(
                farmerId, PaymentStatus.SUCCESS);
        List<FarmerRefundRow> refundRows = orderRows.isEmpty()
                ? List.of()
                : refundRepository.findRefundRowsForFarmer(farmerId, EFFECTIVE_REFUND_STATUSES);
        Set<UUID> failedOrderIds = (orderRows.isEmpty() || paymentRepository == null)
                ? Set.of()
                : new HashSet<>(paymentRepository.findOrderIdsByFarmerIdAndPaymentStatus(farmerId, PaymentStatus.FAILED));

        Map<UUID, BigDecimal> unitsByFo = new HashMap<>();
        if (!orderRows.isEmpty()) {
            for (FarmerOrderUnitsRow unitRow : orderItemRepository.sumUnitsByFarmerOrderSince(
                    farmerId, unitsSince, OrderStatus.CANCELLED, EXCLUDED_REVENUE_STATUSES)) {
                unitsByFo.put(unitRow.getFarmerOrderId(), nonNull(unitRow.getUnitsSold()));
            }
        }

        RefundAllocation refunds = RefundAllocation.from(refundRows);

        SalesTotals totals = buildSalesTotals(orderRows, refunds, failedOrderIds, windowSince);
        List<SalesPeriodSummary> dailySummaries = buildDailySalesSummaries(orderRows, refunds, failedOrderIds, unitsByFo, todayUtc);
        List<SalesPeriodSummary> weeklySummaries = buildWeeklySalesSummaries(orderRows, refunds, failedOrderIds, unitsByFo, todayUtc);
        List<SalesPeriodSummary> monthlySummaries = buildMonthlySalesSummaries(orderRows, refunds, failedOrderIds, unitsByFo, todayUtc);
        TrendAssessment trendAssessment = assessSalesTrend(orderRows, refunds, failedOrderIds, todayUtc, safeWindowDays);

        List<ProductSalesWindowRow> productSalesRows = orderItemRepository.summarizeProductSalesInWindow(
                farmerId,
                windowSince,
                PaymentStatus.SUCCESS,
                PaymentStatus.FAILED,
                OrderStatus.CANCELLED,
                EXCLUDED_REVENUE_STATUSES,
                BigDecimal.ZERO);
        List<Product> activeProducts = productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(farmerId);

        List<ProductSalesComparison> comparisons = buildProductComparisons(productSalesRows, activeProducts);
        List<ProductSalesComparison> bestSelling = comparisons.stream()
                .filter(p -> p.qualifyingOrderCount() > 0)
                .limit(8)
                .toList();
        List<SlowMovingProductInsight> slowMoving = buildSlowMovingInsights(productSalesRows, activeProducts, safeWindowDays);

        return new FarmerSalesAnalyticsResponse(
                safeWindowDays,
                now,
                totals,
                trendAssessment,
                dailySummaries,
                weeklySummaries,
                monthlySummaries,
                bestSelling,
                slowMoving,
                comparisons
        );
    }

    private SalesTotals buildSalesTotals(
            List<FarmerOrderAnalyticsRow> orderRows,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            Instant windowSince) {
        long qualifying = 0;
        long completed = 0;
        long verifiedPaid = 0;
        long excludedCancelled = 0;
        long failedPaymentOrders = 0;
        BigDecimal verifiedCompletedRev = BigDecimal.ZERO;
        BigDecimal totalVerifiedRev = BigDecimal.ZERO;
        BigDecimal pendingSettlementRev = BigDecimal.ZERO;

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (row.getCreatedAt() != null && row.getCreatedAt().isBefore(windowSince)) {
                continue;
            }
            if (isExcludedOrder(row)) {
                excludedCancelled++;
                continue;
            }
            boolean isPaidSuccess = row.getSuccessPaymentStatus() == PaymentStatus.SUCCESS;
            boolean hasFailedPaymentOnly = !isPaidSuccess && failedOrderIds.contains(row.getOrderId());
            if (hasFailedPaymentOnly) {
                failedPaymentOrders++;
                continue;
            }

            qualifying++;
            if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
                completed++;
            }
            BigDecimal gross = nonNull(row.getFarmerOrderTotalAmount());
            if (isPaidSuccess) {
                verifiedPaid++;
                BigDecimal net = subtractRefundCapped(gross, refunds.refundForRow(row));
                totalVerifiedRev = totalVerifiedRev.add(net);
                if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
                    verifiedCompletedRev = verifiedCompletedRev.add(net);
                }
            } else {
                pendingSettlementRev = pendingSettlementRev.add(gross);
            }
        }

        BigDecimal avgVerifiedOrderVal = verifiedPaid > 0
                ? totalVerifiedRev.divide(BigDecimal.valueOf(verifiedPaid), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new SalesTotals(
                qualifying,
                completed,
                verifiedPaid,
                excludedCancelled,
                failedPaymentOrders,
                normalizeScale(verifiedCompletedRev),
                normalizeScale(totalVerifiedRev),
                normalizeScale(pendingSettlementRev),
                normalizeScale(refunds.totalRefunded()),
                avgVerifiedOrderVal
        );
    }

    private List<SalesPeriodSummary> buildDailySalesSummaries(
            List<FarmerOrderAnalyticsRow> orderRows,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            Map<UUID, BigDecimal> unitsByFo,
            LocalDate todayUtc) {
        LocalDate start = todayUtc.minusDays(TREND_DAYS - 1L);
        Map<String, MutablePeriodBucket> buckets = new LinkedHashMap<>();
        for (int i = 0; i < TREND_DAYS; i++) {
            LocalDate day = start.plusDays(i);
            String key = day.toString();
            buckets.put(key, new MutablePeriodBucket(key, day.format(SHORT_DAY_FMT)));
        }

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (row.getCreatedAt() == null) continue;
            LocalDate day = LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC);
            MutablePeriodBucket bucket = buckets.get(day.toString());
            if (bucket != null) {
                accumulatePeriodBucket(bucket, row, refunds, failedOrderIds, unitsByFo);
            }
        }
        return toPeriodSummaries(buckets);
    }

    private List<SalesPeriodSummary> buildWeeklySalesSummaries(
            List<FarmerOrderAnalyticsRow> orderRows,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            Map<UUID, BigDecimal> unitsByFo,
            LocalDate todayUtc) {
        LocalDate currentWeekStart = todayUtc.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate firstWeekStart = currentWeekStart.minusWeeks(SALES_WEEKLY_BUCKETS - 1L);
        Map<String, MutablePeriodBucket> buckets = new LinkedHashMap<>();
        for (int i = 0; i < SALES_WEEKLY_BUCKETS; i++) {
            LocalDate ws = firstWeekStart.plusWeeks(i);
            String key = ws.toString();
            buckets.put(key, new MutablePeriodBucket(key, "Wk " + ws.format(SHORT_DAY_FMT)));
        }

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (row.getCreatedAt() == null) continue;
            LocalDate weekStart = LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC)
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            MutablePeriodBucket bucket = buckets.get(weekStart.toString());
            if (bucket != null) {
                accumulatePeriodBucket(bucket, row, refunds, failedOrderIds, unitsByFo);
            }
        }
        return toPeriodSummaries(buckets);
    }

    private List<SalesPeriodSummary> buildMonthlySalesSummaries(
            List<FarmerOrderAnalyticsRow> orderRows,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            Map<UUID, BigDecimal> unitsByFo,
            LocalDate todayUtc) {
        YearMonth currentMonth = YearMonth.from(todayUtc);
        YearMonth firstMonth = currentMonth.minusMonths(SALES_MONTHLY_BUCKETS - 1L);
        Map<String, MutablePeriodBucket> buckets = new LinkedHashMap<>();
        for (int i = 0; i < SALES_MONTHLY_BUCKETS; i++) {
            YearMonth ym = firstMonth.plusMonths(i);
            String key = ym.toString();
            buckets.put(key, new MutablePeriodBucket(key, ym.format(MONTH_LABEL_FMT)));
        }

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (row.getCreatedAt() == null) continue;
            YearMonth ym = YearMonth.from(LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC));
            MutablePeriodBucket bucket = buckets.get(ym.toString());
            if (bucket != null) {
                accumulatePeriodBucket(bucket, row, refunds, failedOrderIds, unitsByFo);
            }
        }
        return toPeriodSummaries(buckets);
    }

    private void accumulatePeriodBucket(
            MutablePeriodBucket bucket,
            FarmerOrderAnalyticsRow row,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            Map<UUID, BigDecimal> unitsByFo) {
        if (isExcludedOrder(row)) {
            return;
        }
        boolean isPaidSuccess = row.getSuccessPaymentStatus() == PaymentStatus.SUCCESS;
        if (!isPaidSuccess && failedOrderIds.contains(row.getOrderId())) {
            return;
        }
        bucket.orderCount++;
        if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
            bucket.completedCount++;
        }
        bucket.unitsSold = bucket.unitsSold.add(unitsByFo.getOrDefault(row.getFarmerOrderId(), BigDecimal.ZERO));

        BigDecimal gross = nonNull(row.getFarmerOrderTotalAmount());
        if (isPaidSuccess) {
            bucket.verifiedPaidCount++;
            BigDecimal net = subtractRefundCapped(gross, refunds.refundForRow(row));
            bucket.verifiedPaidRev = bucket.verifiedPaidRev.add(net);
            if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
                bucket.verifiedCompletedRev = bucket.verifiedCompletedRev.add(net);
            }
        } else {
            bucket.pendingSettlementRev = bucket.pendingSettlementRev.add(gross);
        }
    }

    private List<SalesPeriodSummary> toPeriodSummaries(Map<String, MutablePeriodBucket> buckets) {
        List<SalesPeriodSummary> list = new ArrayList<>(buckets.size());
        for (MutablePeriodBucket b : buckets.values()) {
            list.add(new SalesPeriodSummary(
                    b.key,
                    b.label,
                    b.orderCount,
                    b.completedCount,
                    b.verifiedPaidCount,
                    normalizeScale(b.unitsSold),
                    normalizeScale(b.verifiedCompletedRev),
                    normalizeScale(b.verifiedPaidRev),
                    normalizeScale(b.pendingSettlementRev)));
        }
        return list;
    }

    private TrendAssessment assessSalesTrend(
            List<FarmerOrderAnalyticsRow> orderRows,
            RefundAllocation refunds,
            Set<UUID> failedOrderIds,
            LocalDate todayUtc,
            int safeWindowDays) {
        int halfWindow = Math.max(3, safeWindowDays / 2);
        LocalDate splitDate = todayUtc.minusDays(halfWindow - 1L);
        LocalDate windowStart = todayUtc.minusDays(safeWindowDays - 1L);

        long qualifyingOrders = 0;
        Set<LocalDate> activeDays = new HashSet<>();
        long recentOrders = 0;
        long priorOrders = 0;
        BigDecimal recentRev = BigDecimal.ZERO;
        BigDecimal priorRev = BigDecimal.ZERO;

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (isExcludedOrder(row) || row.getCreatedAt() == null) continue;
            boolean isPaidSuccess = row.getSuccessPaymentStatus() == PaymentStatus.SUCCESS;
            if (!isPaidSuccess && failedOrderIds.contains(row.getOrderId())) continue;

            LocalDate day = LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC);
            if (day.isBefore(windowStart) || day.isAfter(todayUtc)) continue;

            qualifyingOrders++;
            activeDays.add(day);
            BigDecimal verifiedNet = isPaidSuccess
                    ? subtractRefundCapped(nonNull(row.getFarmerOrderTotalAmount()), refunds.refundForRow(row))
                    : BigDecimal.ZERO;

            if (!day.isBefore(splitDate)) {
                recentOrders++;
                recentRev = recentRev.add(verifiedNet);
            } else {
                priorOrders++;
                priorRev = priorRev.add(verifiedNet);
            }
        }

        if (qualifyingOrders < MIN_ORDERS_FOR_SALES_TREND || activeDays.size() < 2) {
            return new TrendAssessment(
                    false,
                    TrendDirection.INSUFFICIENT_DATA,
                    TrendDirection.INSUFFICIENT_DATA,
                    "Insufficient historical order data (" + qualifyingOrders + " qualifying order(s) across "
                            + activeDays.size() + " day(s)) to establish a reliable trend or forecast.");
        }

        TrendDirection revDir = compareHalfMetrics(priorRev, recentRev);
        TrendDirection ordDir = compareHalfMetrics(BigDecimal.valueOf(priorOrders), BigDecimal.valueOf(recentOrders));
        return new TrendAssessment(
                true,
                revDir,
                ordDir,
                "Based on " + qualifyingOrders + " qualifying orders over the last " + safeWindowDays
                        + " days (comparing recent " + halfWindow + " days against prior period).");
    }

    private TrendDirection compareHalfMetrics(BigDecimal prior, BigDecimal recent) {
        if (prior.compareTo(BigDecimal.ZERO) <= 0) {
            return recent.compareTo(BigDecimal.ZERO) > 0 ? TrendDirection.UP : TrendDirection.STEADY;
        }
        BigDecimal delta = recent.subtract(prior);
        BigDecimal pctChange = delta.divide(prior, 4, RoundingMode.HALF_UP);
        if (pctChange.compareTo(new BigDecimal("0.10")) >= 0) {
            return TrendDirection.UP;
        }
        if (pctChange.compareTo(new BigDecimal("-0.10")) <= 0) {
            return TrendDirection.DOWN;
        }
        return TrendDirection.STEADY;
    }

    private List<ProductSalesComparison> buildProductComparisons(
            List<ProductSalesWindowRow> salesRows,
            List<Product> activeProducts) {
        Map<UUID, ProductSalesWindowRow> salesByProductId = new HashMap<>();
        BigDecimal totalVerifiedWindowRev = BigDecimal.ZERO;
        for (ProductSalesWindowRow row : salesRows) {
            salesByProductId.put(row.getProductId(), row);
            totalVerifiedWindowRev = totalVerifiedWindowRev.add(nonNull(row.getVerifiedPaidRevenue()));
        }

        List<ProductSalesComparison> combined = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();

        for (ProductSalesWindowRow row : salesRows) {
            seen.add(row.getProductId());
            combined.add(toProductComparison(
                    row.getProductId(),
                    row.getProductName(),
                    row.getCategoryName(),
                    row.getUnit(),
                    row.getApprovalStatus(),
                    row.getAvailableQuantity(),
                    row.getQualifyingOrderCount(),
                    row.getCancelledOrRejectedCount(),
                    row.getUnitsSold(),
                    row.getVerifiedPaidRevenue(),
                    row.getPendingSettlementRevenue(),
                    totalVerifiedWindowRev));
        }

        for (Product product : activeProducts) {
            if (seen.contains(product.getId())) continue;
            combined.add(toProductComparison(
                    product.getId(),
                    product.getName(),
                    product.getCategory() != null ? product.getCategory().getName() : "",
                    product.getUnit(),
                    product.getApprovalStatus(),
                    product.getAvailableQuantity(),
                    0L,
                    0L,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    totalVerifiedWindowRev));
        }

        combined.sort(Comparator
                .comparing(ProductSalesComparison::verifiedPaidRevenue, Comparator.reverseOrder())
                .thenComparing(ProductSalesComparison::unitsSold, Comparator.reverseOrder())
                .thenComparing(ProductSalesComparison::qualifyingOrderCount, Comparator.reverseOrder())
                .thenComparing(ProductSalesComparison::productName, String.CASE_INSENSITIVE_ORDER));

        return assignPerformanceTiers(combined);
    }

    private ProductSalesComparison toProductComparison(
            UUID productId,
            String name,
            String categoryName,
            com.agriconnect.backend.enums.MeasurementUnit unit,
            ApprovalStatus approvalStatus,
            BigDecimal availableQty,
            long qualifyingOrders,
            long cancelledCount,
            BigDecimal unitsSold,
            BigDecimal verifiedRev,
            BigDecimal pendingRev,
            BigDecimal totalVerifiedWindowRev) {
        BigDecimal safeVerified = normalizeScale(verifiedRev);
        BigDecimal sharePct = totalVerifiedWindowRev.compareTo(BigDecimal.ZERO) > 0
                ? safeVerified.multiply(BigDecimal.valueOf(100))
                        .divide(totalVerifiedWindowRev, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new ProductSalesComparison(
                productId,
                name,
                categoryName,
                unit,
                approvalStatus,
                normalizeScale(availableQty),
                qualifyingOrders,
                cancelledCount,
                normalizeScale(unitsSold),
                safeVerified,
                normalizeScale(pendingRev),
                sharePct,
                PerformanceTier.STEADY
        );
    }

    private List<ProductSalesComparison> assignPerformanceTiers(List<ProductSalesComparison> sorted) {
        List<ProductSalesComparison> result = new ArrayList<>(sorted.size());
        int topRank = 0;
        for (ProductSalesComparison item : sorted) {
            PerformanceTier tier;
            if (item.qualifyingOrderCount() == 0) {
                tier = PerformanceTier.NO_ORDERS;
            } else if (topRank < 2 && item.verifiedPaidRevenue().compareTo(BigDecimal.ZERO) > 0) {
                tier = PerformanceTier.TOP_PERFORMER;
                topRank++;
            } else if (item.qualifyingOrderCount() >= 2) {
                tier = PerformanceTier.STEADY;
            } else {
                tier = PerformanceTier.SLOW_MOVING;
            }
            result.add(new ProductSalesComparison(
                    item.productId(),
                    item.productName(),
                    item.categoryName(),
                    item.unit(),
                    item.approvalStatus(),
                    item.availableQuantity(),
                    item.qualifyingOrderCount(),
                    item.cancelledOrRejectedCount(),
                    item.unitsSold(),
                    item.verifiedPaidRevenue(),
                    item.pendingSettlementRevenue(),
                    item.revenueSharePct(),
                    tier));
        }
        return result;
    }

    private List<SlowMovingProductInsight> buildSlowMovingInsights(
            List<ProductSalesWindowRow> salesRows,
            List<Product> activeProducts,
            int safeWindowDays) {
        Map<UUID, ProductSalesWindowRow> salesByProductId = new HashMap<>();
        for (ProductSalesWindowRow row : salesRows) {
            salesByProductId.put(row.getProductId(), row);
        }

        List<SlowMovingProductInsight> slowMoving = new ArrayList<>();
        for (Product product : activeProducts) {
            ProductSalesWindowRow sales = salesByProductId.get(product.getId());
            long orderCount = sales != null ? sales.getQualifyingOrderCount() : 0L;
            BigDecimal unitsSold = sales != null ? normalizeScale(sales.getUnitsSold()) : normalizeScale(BigDecimal.ZERO);

            if (orderCount <= 1L) {
                String reason = orderCount == 0
                        ? "0 qualifying orders in the last " + safeWindowDays + " days."
                        : "Only 1 qualifying order (" + unitsSold + " " + product.getUnit() + ") in the last " + safeWindowDays + " days.";
                slowMoving.add(new SlowMovingProductInsight(
                        product.getId(),
                        product.getName(),
                        product.getCategory() != null ? product.getCategory().getName() : "",
                        product.getUnit(),
                        product.getApprovalStatus(),
                        normalizeScale(product.getAvailableQuantity()),
                        orderCount,
                        unitsSold,
                        product.getCreatedAt(),
                        reason));
            }
        }

        slowMoving.sort(Comparator
                .comparingLong(SlowMovingProductInsight::qualifyingOrderCountInWindow)
                .thenComparing(SlowMovingProductInsight::unitsSoldInWindow)
                .thenComparing(SlowMovingProductInsight::productName, String.CASE_INSENSITIVE_ORDER));
        return slowMoving;
    }

    private static final class MutablePeriodBucket {
        private final String key;
        private final String label;
        private long orderCount;
        private long completedCount;
        private long verifiedPaidCount;
        private BigDecimal unitsSold = BigDecimal.ZERO;
        private BigDecimal verifiedCompletedRev = BigDecimal.ZERO;
        private BigDecimal verifiedPaidRev = BigDecimal.ZERO;
        private BigDecimal pendingSettlementRev = BigDecimal.ZERO;

        private MutablePeriodBucket(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    private ProductInventoryInsight buildProductInventoryInsight(
            Product product,
            ProductDemandWindowRow demandRow,
            ProductTxSummary txSummary,
            LocalDate todayUtc,
            int safeWindowDays,
            List<InventoryAlert> alerts) {
        BigDecimal actualQty = normalizeScale(product.getAvailableQuantity());
        BigDecimal unitsSold = demandRow != null ? normalizeScale(demandRow.getUnitsSold()) : normalizeScale(BigDecimal.ZERO);
        long orderCount = demandRow != null ? demandRow.getOrderCount() : 0L;

        BigDecimal netTxChange = txSummary != null ? normalizeScale(txSummary.netChange) : normalizeScale(BigDecimal.ZERO);
        long txCount = txSummary != null ? txSummary.count : 0L;
        Instant lastMovementAt = maxInstant(
                demandRow != null ? demandRow.getLastOrderAt() : null,
                txSummary != null ? txSummary.lastAt : null);

        boolean sufficientDemandData = orderCount >= MIN_ORDERS_FOR_DEMAND_ESTIMATE
                && unitsSold.compareTo(BigDecimal.ZERO) > 0;

        BigDecimal estimatedDailyDemand = null;
        Integer estimatedDaysLeft = null;
        BigDecimal suggestedRestockQty = null;

        if (sufficientDemandData) {
            BigDecimal exactDaily = unitsSold.divide(BigDecimal.valueOf(safeWindowDays), 4, RoundingMode.HALF_UP);
            if (exactDaily.compareTo(BigDecimal.ZERO) > 0) {
                estimatedDailyDemand = exactDaily.setScale(2, RoundingMode.HALF_UP);
                estimatedDaysLeft = actualQty.divide(exactDaily, 0, RoundingMode.FLOOR).intValue();
                BigDecimal targetStock = exactDaily.multiply(BigDecimal.valueOf(TARGET_STOCK_COVER_DAYS));
                BigDecimal shortfall = targetStock.subtract(actualQty);
                suggestedRestockQty = shortfall.compareTo(BigDecimal.ZERO) > 0
                        ? shortfall.setScale(0, RoundingMode.CEILING).setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else {
                sufficientDemandData = false;
            }
        }

        LocalDate expiry = product.getExpiryDate();
        boolean isExpiringSoon = expiry != null
                && !expiry.isAfter(todayUtc.plusDays(EXPIRY_SOON_DAYS))
                && actualQty.compareTo(BigDecimal.ZERO) > 0;

        InventoryHealthStatus healthStatus;
        if (actualQty.compareTo(BigDecimal.ZERO) <= 0) {
            healthStatus = InventoryHealthStatus.OUT_OF_STOCK;
        } else if (actualQty.compareTo(LOW_STOCK_THRESHOLD) <= 0) {
            healthStatus = InventoryHealthStatus.LOW_STOCK;
        } else if (isExpiringSoon) {
            healthStatus = InventoryHealthStatus.EXPIRING_SOON;
        } else if (estimatedDaysLeft != null && estimatedDaysLeft < WATCH_DAYS_OF_COVER_THRESHOLD) {
            healthStatus = InventoryHealthStatus.WATCH;
        } else {
            healthStatus = InventoryHealthStatus.HEALTHY;
        }

        boolean restockRequired = healthStatus == InventoryHealthStatus.OUT_OF_STOCK
                || healthStatus == InventoryHealthStatus.LOW_STOCK
                || healthStatus == InventoryHealthStatus.WATCH;

        if (healthStatus == InventoryHealthStatus.OUT_OF_STOCK) {
            alerts.add(new InventoryAlert(
                    AlertSeverity.CRITICAL,
                    AlertType.OUT_OF_STOCK,
                    product.getId(),
                    product.getName(),
                    actualQty,
                    product.getUnit(),
                    product.getName() + " is out of stock (0 " + product.getUnit() + " actual). Review and approve a restock to resume sales."));
        } else if (healthStatus == InventoryHealthStatus.LOW_STOCK) {
            alerts.add(new InventoryAlert(
                    AlertSeverity.WARNING,
                    AlertType.LOW_STOCK,
                    product.getId(),
                    product.getName(),
                    actualQty,
                    product.getUnit(),
                    product.getName() + " is running low (" + actualQty + " " + product.getUnit() + " remaining)."));
        } else if (healthStatus == InventoryHealthStatus.WATCH) {
            alerts.add(new InventoryAlert(
                    AlertSeverity.INFO,
                    AlertType.HIGH_DEMAND_WATCH,
                    product.getId(),
                    product.getName(),
                    actualQty,
                    product.getUnit(),
                    product.getName() + " has an estimated " + estimatedDaysLeft + " day(s) of stock cover based on recent order velocity."));
        }

        if (isExpiringSoon) {
            alerts.add(new InventoryAlert(
                    AlertSeverity.WARNING,
                    AlertType.EXPIRING_SOON,
                    product.getId(),
                    product.getName(),
                    actualQty,
                    product.getUnit(),
                    product.getName() + " expires on " + expiry + ". Clear current stock before restocking."));
        }

        String advisoryReason = buildInventoryAdvisoryReason(
                healthStatus,
                sufficientDemandData,
                orderCount,
                unitsSold,
                safeWindowDays,
                estimatedDaysLeft,
                suggestedRestockQty,
                product.getUnit().name(),
                isExpiringSoon);

        return new ProductInventoryInsight(
                product.getId(),
                product.getName(),
                product.getCategory() != null ? product.getCategory().getName() : "",
                product.getUnit(),
                product.getApprovalStatus(),
                actualQty,
                expiry,
                healthStatus,
                restockRequired,
                unitsSold,
                orderCount,
                netTxChange,
                txCount,
                lastMovementAt,
                sufficientDemandData,
                estimatedDailyDemand,
                estimatedDaysLeft,
                suggestedRestockQty,
                advisoryReason
        );
    }

    private String buildInventoryAdvisoryReason(
            InventoryHealthStatus status,
            boolean sufficientDemandData,
            long orderCount,
            BigDecimal unitsSold,
            int windowDays,
            Integer estimatedDaysLeft,
            BigDecimal suggestedRestockQty,
            String unit,
            boolean expiringSoon) {
        if (expiringSoon && status == InventoryHealthStatus.EXPIRING_SOON) {
            return "Actual stock expires within " + EXPIRY_SOON_DAYS + " days; prioritize selling existing batch before adding stock.";
        }
        if (!sufficientDemandData) {
            if (status == InventoryHealthStatus.OUT_OF_STOCK || status == InventoryHealthStatus.LOW_STOCK) {
                return "Insufficient historical demand (" + orderCount + " order(s) in " + windowDays
                        + "d) to estimate restock quantity. Review actual stock and restock manually if needed.";
            }
            return "Insufficient historical demand (" + orderCount + " order(s) in " + windowDays
                    + "d). Actual inventory appears healthy.";
        }
        if (suggestedRestockQty != null && suggestedRestockQty.compareTo(BigDecimal.ZERO) > 0) {
            return "Estimated 14-day restock advisory (+" + suggestedRestockQty + " " + unit + ") from "
                    + orderCount + " orders (" + unitsSold + " " + unit + " in " + windowDays
                    + "d; ~" + estimatedDaysLeft + "d cover left). Requires farmer approval.";
        }
        return "Estimated ~" + estimatedDaysLeft + " day(s) of stock cover based on "
                + orderCount + " orders (" + unitsSold + " " + unit + " in " + windowDays + "d). No restock needed now.";
    }

    private InventoryMovementTrend buildInventoryMovementTrend(
            List<FarmerInventoryTxRow> txRows,
            LocalDate todayUtc,
            int safeWindowDays) {
        int trendDays = Math.min(safeWindowDays, TREND_DAYS);
        LocalDate startDay = todayUtc.minusDays(trendDays - 1L);

        Map<LocalDate, MutableMovementBucket> dailyBuckets = new LinkedHashMap<>();
        for (int i = 0; i < trendDays; i++) {
            LocalDate d = startDay.plusDays(i);
            dailyBuckets.put(d, new MutableMovementBucket(d));
        }

        BigDecimal addedTotal = BigDecimal.ZERO;
        BigDecimal soldTotal = BigDecimal.ZERO;
        BigDecimal restoredTotal = BigDecimal.ZERO;
        BigDecimal netTotal = BigDecimal.ZERO;

        for (FarmerInventoryTxRow row : txRows) {
            BigDecimal change = nonNull(row.getQuantityChange());
            netTotal = netTotal.add(change);

            InventoryTransactionType type = row.getType();
            BigDecimal addedDelta = BigDecimal.ZERO;
            BigDecimal soldDelta = BigDecimal.ZERO;

            if (type == InventoryTransactionType.SALE) {
                soldDelta = change.abs();
                soldTotal = soldTotal.add(soldDelta);
            } else if (type == InventoryTransactionType.CANCELLATION_RESTORE) {
                restoredTotal = restoredTotal.add(change.max(BigDecimal.ZERO));
                addedDelta = change.max(BigDecimal.ZERO);
            } else if (change.compareTo(BigDecimal.ZERO) > 0) {
                addedDelta = change;
                addedTotal = addedTotal.add(addedDelta);
            } else if (change.compareTo(BigDecimal.ZERO) < 0) {
                soldDelta = change.abs();
                soldTotal = soldTotal.add(soldDelta);
            }

            if (row.getCreatedAt() != null) {
                LocalDate day = LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC);
                MutableMovementBucket bucket = dailyBuckets.get(day);
                if (bucket != null) {
                    bucket.txCount++;
                    bucket.unitsAdded = bucket.unitsAdded.add(addedDelta);
                    bucket.unitsSold = bucket.unitsSold.add(soldDelta);
                }
            }
        }

        List<DailyMovementPoint> dailyPoints = new ArrayList<>(trendDays);
        for (MutableMovementBucket bucket : dailyBuckets.values()) {
            dailyPoints.add(new DailyMovementPoint(
                    bucket.date,
                    bucket.txCount,
                    normalizeScale(bucket.unitsAdded),
                    normalizeScale(bucket.unitsSold)));
        }

        return new InventoryMovementTrend(
                txRows.size(),
                normalizeScale(addedTotal),
                normalizeScale(soldTotal),
                normalizeScale(restoredTotal),
                normalizeScale(netTotal),
                !txRows.isEmpty(),
                dailyPoints
        );
    }

    private Map<UUID, ProductTxSummary> groupTransactionsByProduct(List<FarmerInventoryTxRow> txRows) {
        Map<UUID, ProductTxSummary> grouped = new HashMap<>();
        for (FarmerInventoryTxRow row : txRows) {
            ProductTxSummary summary = grouped.computeIfAbsent(row.getProductId(), id -> new ProductTxSummary());
            summary.count++;
            summary.netChange = summary.netChange.add(nonNull(row.getQuantityChange()));
            summary.lastAt = maxInstant(summary.lastAt, row.getCreatedAt());
        }
        return grouped;
    }

    private static int healthUrgencyRank(InventoryHealthStatus status) {
        return switch (status) {
            case OUT_OF_STOCK -> 0;
            case LOW_STOCK -> 1;
            case EXPIRING_SOON -> 2;
            case WATCH -> 3;
            case HEALTHY -> 4;
        };
    }

    private static int severityRank(AlertSeverity severity) {
        return switch (severity) {
            case CRITICAL -> 0;
            case WARNING -> 1;
            case INFO -> 2;
        };
    }

    private static Instant maxInstant(Instant a, Instant b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    private static final class ProductTxSummary {
        private long count;
        private BigDecimal netChange = BigDecimal.ZERO;
        private Instant lastAt;
    }

    private static final class MutableMovementBucket {
        private final LocalDate date;
        private long txCount;
        private BigDecimal unitsAdded = BigDecimal.ZERO;
        private BigDecimal unitsSold = BigDecimal.ZERO;

        private MutableMovementBucket(LocalDate date) {
            this.date = date;
        }
    }

    private InventorySummary loadInventorySummary(UUID farmerId, LocalDate todayUtc) {
        long totalListed = productRepository.countByFarmerIdAndActiveTrue(farmerId);
        long approved = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.APPROVED);
        long pending = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.PENDING);
        long rejected = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.REJECTED);

        BigDecimal totalUnits = normalizeScale(
                productRepository.sumAvailableQuantityByFarmerIdAndActiveTrue(farmerId));
        long inStock = productRepository.countByFarmerIdAndActiveTrueAndAvailableQuantityGreaterThan(
                farmerId, LOW_STOCK_THRESHOLD);
        long lowStock = productRepository
                .countByFarmerIdAndActiveTrueAndAvailableQuantityGreaterThanAndAvailableQuantityLessThanEqual(
                        farmerId, BigDecimal.ZERO, LOW_STOCK_THRESHOLD);
        long outOfStock = productRepository
                .countByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqual(farmerId, BigDecimal.ZERO);
        long expiringSoon = productRepository.countByFarmerIdAndActiveTrueAndExpiryDateBetween(
                farmerId, todayUtc, todayUtc.plusDays(EXPIRY_SOON_DAYS));

        return new InventorySummary(
                totalListed,
                approved,
                pending,
                rejected,
                totalUnits,
                inStock,
                lowStock,
                outOfStock,
                expiringSoon
        );
    }

    private OrderSummary summarizeOrders(List<FarmerOrderAnalyticsRow> rows) {
        long pending = 0;
        long inTransit = 0;
        long completed = 0;
        long cancelledOrRejected = 0;

        for (FarmerOrderAnalyticsRow row : rows) {
            if (isExcludedOrder(row)) {
                cancelledOrRejected++;
            } else if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
                completed++;
            } else if (PENDING_ORDER_STATUSES.contains(row.getFarmerOrderStatus())) {
                pending++;
            } else if (IN_TRANSIT_ORDER_STATUSES.contains(row.getFarmerOrderStatus())) {
                inTransit++;
            }
        }

        return new OrderSummary(rows.size(), pending, inTransit, completed, cancelledOrRejected);
    }

    private RevenueSummary summarizeRevenue(List<FarmerOrderAnalyticsRow> orderRows,
                                            List<FarmerRefundRow> refundRows) {
        RefundAllocation refunds = RefundAllocation.from(refundRows);

        BigDecimal verifiedCompleted = BigDecimal.ZERO;
        BigDecimal verifiedInProgress = BigDecimal.ZERO;
        BigDecimal pendingSettlement = BigDecimal.ZERO;
        long verifiedPaidOrders = 0;

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (isExcludedOrder(row)) {
                continue;
            }
            BigDecimal gross = nonNull(row.getFarmerOrderTotalAmount());
            if (row.getSuccessPaymentStatus() == PaymentStatus.SUCCESS) {
                verifiedPaidOrders++;
                BigDecimal net = subtractRefundCapped(gross, refunds.refundForRow(row));
                if (row.getFarmerOrderStatus() == FarmerOrderStatus.DELIVERED) {
                    verifiedCompleted = verifiedCompleted.add(net);
                } else {
                    verifiedInProgress = verifiedInProgress.add(net);
                }
            } else {
                pendingSettlement = pendingSettlement.add(gross);
            }
        }

        BigDecimal totalVerifiedPaid = verifiedCompleted.add(verifiedInProgress);

        return new RevenueSummary(
                normalizeScale(verifiedCompleted),
                normalizeScale(verifiedInProgress),
                normalizeScale(totalVerifiedPaid),
                normalizeScale(pendingSettlement),
                normalizeScale(refunds.totalRefunded()),
                verifiedPaidOrders
        );
    }

    private List<BestProductSummary> loadBestPerformingProducts(UUID farmerId) {
        List<FarmerProductPerformanceRow> rows = orderItemRepository.findBestPerformingProductsByFarmerId(
                farmerId,
                PaymentStatus.SUCCESS,
                OrderStatus.CANCELLED,
                EXCLUDED_REVENUE_STATUSES,
                BigDecimal.ZERO,
                PageRequest.of(0, TOP_PRODUCTS_LIMIT));

        return rows.stream()
                .map(row -> new BestProductSummary(
                        row.getProductId(),
                        row.getProductName(),
                        row.getUnit(),
                        normalizeScale(row.getAvailableQuantity()),
                        row.getApprovalStatus(),
                        row.getOrderCount(),
                        normalizeScale(row.getUnitsSold()),
                        normalizeScale(row.getVerifiedPaidRevenue()),
                        normalizeScale(row.getTotalBookedRevenue())))
                .toList();
    }

    private List<DailyTrendPoint> buildRecentSalesTrends(UUID farmerId,
                                                         List<FarmerOrderAnalyticsRow> orderRows,
                                                         List<FarmerRefundRow> refundRows,
                                                         LocalDate todayUtc) {
        LocalDate startDay = todayUtc.minusDays(TREND_DAYS - 1L);
        Instant sinceInstant = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();

        Map<LocalDate, MutableDayBucket> buckets = new LinkedHashMap<>();
        for (int i = 0; i < TREND_DAYS; i++) {
            LocalDate day = startDay.plusDays(i);
            buckets.put(day, new MutableDayBucket(day));
        }

        Map<UUID, BigDecimal> unitsByFo = new HashMap<>();
        if (!orderRows.isEmpty()) {
            for (FarmerOrderUnitsRow unitRow : orderItemRepository.sumUnitsByFarmerOrderSince(
                    farmerId,
                    sinceInstant,
                    OrderStatus.CANCELLED,
                    EXCLUDED_REVENUE_STATUSES)) {
                unitsByFo.put(unitRow.getFarmerOrderId(), nonNull(unitRow.getUnitsSold()));
            }
        }

        RefundAllocation refunds = RefundAllocation.from(refundRows);

        for (FarmerOrderAnalyticsRow row : orderRows) {
            if (isExcludedOrder(row) || row.getCreatedAt() == null) {
                continue;
            }
            LocalDate orderDay = LocalDate.ofInstant(row.getCreatedAt(), ZoneOffset.UTC);
            MutableDayBucket bucket = buckets.get(orderDay);
            if (bucket == null) {
                continue;
            }
            bucket.orderCount++;
            bucket.unitsSold = bucket.unitsSold.add(unitsByFo.getOrDefault(row.getFarmerOrderId(), BigDecimal.ZERO));

            BigDecimal gross = nonNull(row.getFarmerOrderTotalAmount());
            if (row.getSuccessPaymentStatus() == PaymentStatus.SUCCESS) {
                BigDecimal net = subtractRefundCapped(gross, refunds.refundForRow(row));
                bucket.verifiedPaidRevenue = bucket.verifiedPaidRevenue.add(net);
            } else {
                bucket.pendingSettlementRevenue = bucket.pendingSettlementRevenue.add(gross);
            }
        }

        List<DailyTrendPoint> points = new ArrayList<>(TREND_DAYS);
        for (MutableDayBucket bucket : buckets.values()) {
            points.add(new DailyTrendPoint(
                    bucket.date,
                    bucket.orderCount,
                    normalizeScale(bucket.verifiedPaidRevenue),
                    normalizeScale(bucket.pendingSettlementRevenue),
                    normalizeScale(bucket.unitsSold)));
        }
        return points;
    }

    private boolean isExcludedOrder(FarmerOrderAnalyticsRow row) {
        return row.getOrderStatus() == OrderStatus.CANCELLED
                || EXCLUDED_REVENUE_STATUSES.contains(row.getFarmerOrderStatus());
    }

    private static BigDecimal subtractRefundCapped(BigDecimal gross, BigDecimal refund) {
        BigDecimal net = gross.subtract(refund);
        return net.compareTo(BigDecimal.ZERO) > 0 ? net : BigDecimal.ZERO;
    }

    private static BigDecimal nonNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static BigDecimal normalizeScale(BigDecimal value) {
        return nonNull(value).setScale(2, RoundingMode.HALF_UP);
    }

    private static final class MutableDayBucket {
        private final LocalDate date;
        private long orderCount;
        private BigDecimal verifiedPaidRevenue = BigDecimal.ZERO;
        private BigDecimal pendingSettlementRevenue = BigDecimal.ZERO;
        private BigDecimal unitsSold = BigDecimal.ZERO;

        private MutableDayBucket(LocalDate date) {
            this.date = date;
        }
    }

    private static final class RefundAllocation {
        private final Map<UUID, BigDecimal> byFarmerOrder;
        private final Map<UUID, BigDecimal> orderLevelByOrder;
        private final BigDecimal total;

        private RefundAllocation(Map<UUID, BigDecimal> byFarmerOrder,
                                 Map<UUID, BigDecimal> orderLevelByOrder,
                                 BigDecimal total) {
            this.byFarmerOrder = byFarmerOrder;
            this.orderLevelByOrder = orderLevelByOrder;
            this.total = total;
        }

        private static RefundAllocation from(List<FarmerRefundRow> rows) {
            Map<UUID, BigDecimal> byFo = new HashMap<>();
            Map<UUID, BigDecimal> byOrder = new HashMap<>();
            BigDecimal sum = BigDecimal.ZERO;
            for (FarmerRefundRow row : rows) {
                BigDecimal amt = nonNull(row.getAmount());
                sum = sum.add(amt);
                if (row.getFarmerOrderId() != null) {
                    byFo.merge(row.getFarmerOrderId(), amt, BigDecimal::add);
                } else if (row.getOrderId() != null) {
                    byOrder.merge(row.getOrderId(), amt, BigDecimal::add);
                }
            }
            return new RefundAllocation(byFo, byOrder, sum);
        }

        private BigDecimal refundForRow(FarmerOrderAnalyticsRow row) {
            BigDecimal direct = byFarmerOrder.getOrDefault(row.getFarmerOrderId(), BigDecimal.ZERO);
            BigDecimal orderRefund = orderLevelByOrder.getOrDefault(row.getOrderId(), BigDecimal.ZERO);
            if (orderRefund.compareTo(BigDecimal.ZERO) <= 0) {
                return direct;
            }
            BigDecimal foTotal = nonNull(row.getFarmerOrderTotalAmount());
            BigDecimal orderTotal = nonNull(row.getOrderTotalAmount());
            if (orderTotal.compareTo(BigDecimal.ZERO) <= 0 || foTotal.compareTo(orderTotal) >= 0) {
                return direct.add(orderRefund);
            }
            BigDecimal share = orderRefund.multiply(foTotal).divide(orderTotal, 2, RoundingMode.HALF_UP);
            return direct.add(share);
        }

        private BigDecimal totalRefunded() {
            return total;
        }
    }
}
