package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.TrendDirection;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository.FarmerOrderAnalyticsRow;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.OrderItemRepository.ProductDemandWindowRow;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.repository.RefundRepository.FarmerRefundRow;
import com.agriconnect.backend.service.impl.FarmerIntelligenceServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FarmerIntelligenceServiceUnitTest {

    @Mock
    private FarmerProfileRepository farmerProfileRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private FarmerOrderRepository farmerOrderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private RefundRepository refundRepository;
    @Mock
    private InventoryTransactionRepository inventoryTransactionRepository;
    @Mock
    private PaymentRepository paymentRepository;

    @Test
    void computesProratedRefundsUpwardTrendsAndSuggestedRestockFromDemandVelocity() {
        UUID userId = UUID.randomUUID();
        UUID farmerId = UUID.randomUUID();
        FarmerProfile farmer = new FarmerProfile();
        ReflectionTestUtils.setField(farmer, "id", farmerId);
        farmer.setUser(new User());
        farmer.setFarmName("Kaveri Greens");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);
        when(farmerProfileRepository.findByUserId(userId)).thenReturn(Optional.of(farmer));

        // 4 orders across prior half & recent half of 30d window showing UP trend
        UUID sharedMultiFarmerOrder = UUID.randomUUID();
        List<FarmerOrderAnalyticsRow> rows = List.of(
                row(UUID.randomUUID(), sharedMultiFarmerOrder, FarmerOrderStatus.DELIVERED, OrderStatus.COMPLETED,
                        "400.00", "200.00", "2026-12-28T10:00:00Z", PaymentStatus.SUCCESS),
                row(UUID.randomUUID(), UUID.randomUUID(), FarmerOrderStatus.DELIVERED, OrderStatus.COMPLETED,
                        "300.00", "300.00", "2026-12-27T10:00:00Z", PaymentStatus.SUCCESS),
                row(UUID.randomUUID(), UUID.randomUUID(), FarmerOrderStatus.DELIVERED, OrderStatus.COMPLETED,
                        "100.00", "100.00", "2026-12-05T10:00:00Z", PaymentStatus.SUCCESS),
                row(UUID.randomUUID(), UUID.randomUUID(), FarmerOrderStatus.DELIVERED, OrderStatus.COMPLETED,
                        "100.00", "100.00", "2026-12-04T10:00:00Z", PaymentStatus.SUCCESS)
        );
        when(farmerOrderRepository.findAnalyticsRowsByFarmerId(farmerId, PaymentStatus.SUCCESS)).thenReturn(rows);

        // Order-level refund of 100.00 on 400.00 order where farmer share is 200.00 -> 50.00 prorated refund
        FarmerRefundRow proratedRefund = new FarmerRefundRow() {
            @Override public UUID getOrderId() { return sharedMultiFarmerOrder; }
            @Override public UUID getFarmerOrderId() { return null; }
            @Override public BigDecimal getAmount() { return new BigDecimal("100.00"); }
        };
        when(refundRepository.findRefundRowsForFarmer(eq(farmerId), any())).thenReturn(List.of(proratedRefund));
        when(paymentRepository.findOrderIdsByFarmerIdAndPaymentStatus(farmerId, PaymentStatus.FAILED)).thenReturn(List.of());
        when(orderItemRepository.sumUnitsByFarmerOrderSince(eq(farmerId), any(), any(), any())).thenReturn(List.of());
        when(orderItemRepository.summarizeProductSalesInWindow(eq(farmerId), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(farmerId))
                .thenReturn(List.of());

        FarmerIntelligenceServiceImpl service = new FarmerIntelligenceServiceImpl(
                farmerProfileRepository,
                productRepository,
                farmerOrderRepository,
                orderItemRepository,
                refundRepository,
                inventoryTransactionRepository,
                paymentRepository,
                fixedClock);

        // Also verifies window clamping (<7 -> 7, >90 -> 90) and UP trend with prorated refund (200-50 + 300 + 100 + 100 = 650)
        FarmerSalesAnalyticsResponse sales = service.getSalesAnalytics(userId, 30);
        assertTrue(sales.trendAssessment().sufficientHistoricalData());
        assertEquals(TrendDirection.UP, sales.trendAssessment().revenueTrendDirection());
        assertEquals(new BigDecimal("650.00"), sales.totals().verifiedCompletedRevenue());
        assertEquals(7, service.getSalesAnalytics(userId, 2).windowDays());
        assertEquals(90, service.getSalesAnalytics(userId, 180).windowDays());

        // Fast-moving item with 60 units sold over 30d (2/day) and 8 units left -> WATCH (<7d cover), suggested +20
        Product fastSpinach = new Product();
        ReflectionTestUtils.setField(fastSpinach, "id", UUID.randomUUID());
        fastSpinach.setFarmer(farmer);
        Category cat = new Category();
        cat.setName("Vegetables");
        fastSpinach.setCategory(cat);
        fastSpinach.setName("Fresh Spinach");
        fastSpinach.setUnit(MeasurementUnit.KG);
        fastSpinach.setApprovalStatus(ApprovalStatus.APPROVED);
        fastSpinach.setAvailableQuantity(new BigDecimal("8.00"));
        fastSpinach.setActive(true);

        UUID spinachId = fastSpinach.getId();
        ProductDemandWindowRow spinachDemand = new ProductDemandWindowRow() {
            @Override public UUID getProductId() { return spinachId; }
            @Override public long getOrderCount() { return 5L; }
            @Override public BigDecimal getUnitsSold() { return new BigDecimal("60.00"); }
            @Override public Instant getLastOrderAt() { return Instant.parse("2026-12-28T10:00:00Z"); }
        };
        when(productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(farmerId))
                .thenReturn(List.of(fastSpinach));
        when(orderItemRepository.summarizeProductDemandSince(eq(farmerId), any(), any(), any()))
                .thenReturn(List.of(spinachDemand));
        when(inventoryTransactionRepository.findFarmerTransactionsSince(eq(farmerId), any())).thenReturn(List.of());

        FarmerInventoryInsightResponse inv = service.getInventoryInsights(userId, 30);
        assertEquals(1, inv.products().size());
        var item = inv.products().get(0);
        assertEquals(FarmerInventoryInsightResponse.InventoryHealthStatus.WATCH, item.healthStatus());
        assertTrue(item.restockRequired());
        assertTrue(item.sufficientDemandData());
        assertEquals(new BigDecimal("2.00"), item.estimatedDailyDemand());
        assertEquals(4, item.estimatedDaysOfStockLeft());
        assertNotNull(item.suggestedRestockQuantity());
        assertEquals(new BigDecimal("20.00"), item.suggestedRestockQuantity());
        assertFalse(inv.alerts().isEmpty());
    }

    private FarmerOrderAnalyticsRow row(UUID foId, UUID orderId, FarmerOrderStatus foStatus, OrderStatus oStatus,
                                      String orderTotal, String foTotal, String createdAt, PaymentStatus payStatus) {
        return new FarmerOrderAnalyticsRow() {
            @Override public UUID getFarmerOrderId() { return foId; }
            @Override public UUID getOrderId() { return orderId; }
            @Override public FarmerOrderStatus getFarmerOrderStatus() { return foStatus; }
            @Override public OrderStatus getOrderStatus() { return oStatus; }
            @Override public BigDecimal getOrderTotalAmount() { return new BigDecimal(orderTotal); }
            @Override public BigDecimal getFarmerOrderTotalAmount() { return new BigDecimal(foTotal); }
            @Override public Instant getCreatedAt() { return Instant.parse(createdAt); }
            @Override public PaymentStatus getSuccessPaymentStatus() { return payStatus; }
        };
    }
}
