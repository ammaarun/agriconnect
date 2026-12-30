package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerAssistantQueryRequest;
import com.agriconnect.backend.dto.FarmerAssistantResponse;
import com.agriconnect.backend.dto.FarmerContextResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.BestProductSummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.InventorySummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.OrderSummary;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.RevenueSummary;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryHealthSummary;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryMovementTrend;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.SalesTotals;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.TrendAssessment;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.TrendDirection;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.impl.FarmerAssistantServiceImpl;
import com.agriconnect.backend.service.impl.GeminiAdvisoryClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FarmerAssistantServiceUnitTest {

    @Mock
    private FarmerProfileRepository farmerProfileRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private MekoContextLinkRepository contextLinkRepository;
    @Mock
    private FarmerIntelligenceService farmerIntelligenceService;
    @Mock
    private DemandAggregationService demandAggregationService;
    @Mock
    private UserContextService userContextService;
    @Mock
    private ContextIdentityService contextIdentityService;
    @Mock
    private MekoGateway mekoGateway;
    @Mock
    private GeminiAdvisoryClient geminiClient;

    @Test
    void sanitizesPiiUsesMekoContextAndFallsBackGracefullyOnOutages() {
        UUID userId = UUID.randomUUID();
        UUID farmerId = UUID.randomUUID();
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        FarmerProfile farmer = new FarmerProfile();
        ReflectionTestUtils.setField(farmer, "id", farmerId);
        farmer.setUser(user);
        farmer.setFarmName("Deccan Valley");
        farmer.setState("Telangana");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);

        when(farmerProfileRepository.findByUserId(userId)).thenReturn(Optional.of(farmer));
        when(productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(farmerId))
                .thenReturn(List.of());
        when(userContextService.resolveOrAssignFarmerAgentKey(userId)).thenReturn("farm-a1b2c3d4e5f67890");
        when(userContextService.getFarmerContext(userId)).thenReturn(new FarmerContextResponse(
                "farm-a1b2c3d4e5f67890", "Telangana", 1, 0, 0,
                List.of("Spices"), "Weekend buyers", null, "Summer",
                List.of(), true, null, 1, 1, Instant.now().plusSeconds(3600)));
        when(demandAggregationService.buildAnonymizedDemandSnapshot())
                .thenReturn(new DemandAggregationService.DemandSnapshot(List.of(), List.of("millet"), ""));

        stubSampleAnalytics(userId);

        // 1. Meko outage + Gemini unconfigured -> clean local fallback without throwing
        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenThrow(new RuntimeException("Meko timeout"));
        when(geminiClient.isConfigured()).thenReturn(false);

        FarmerAssistantServiceImpl service = new FarmerAssistantServiceImpl(
                farmerProfileRepository,
                productRepository,
                productImageRepository,
                contextLinkRepository,
                farmerIntelligenceService,
                demandAggregationService,
                userContextService,
                contextIdentityService,
                mekoGateway,
                geminiClient,
                new PiiSanitizerService(),
                null,
                "farmer-dp-test",
                Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC));

        FarmerAssistantResponse fallbackRes = service.ask(
                userId,
                new FarmerAssistantQueryRequest("Which products are selling best? Contact me at test@example.com or 9876543210", null));

        assertFalse(fallbackRes.mekoConnected());
        assertFalse(fallbackRes.geminiUsed());
        assertTrue(fallbackRes.advisoryOnly());
        assertEquals("farm-a1b2c3d4e5f67890", fallbackRes.isolatedScopeKey());
        assertTrue(fallbackRes.answer().contains("Organic Turmeric"));

        // 2. Meko connected + Gemini enabled -> retrieves KB/memories, sends sanitized trace with zero PII
        when(mekoGateway.contextSearch(eq("farmer-dp-test"), eq("farm-a1b2c3d4e5f67890"), anyString(), eq("auto"), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(
                        List.of(),
                        List.of(),
                        List.of(new MekoGateway.MekoContextHit("knowledge_base", "kb-1", "High demand for Organic Spices", "semantic"))));
        when(geminiClient.isConfigured()).thenReturn(true);
        when(geminiClient.generateText(anyString()))
                .thenReturn(Optional.of("Focus on Organic Turmeric inventory and highlight Telangana harvest."));

        FarmerAssistantResponse connectedRes = service.ask(
                userId,
                new FarmerAssistantQueryRequest("How are sales performing? My token is eyJhbGciOiJIUzI1NiJ9.payload123.sig123456", null));

        assertTrue(connectedRes.mekoConnected());
        assertTrue(connectedRes.geminiUsed());
        assertTrue(connectedRes.answer().contains("Organic Turmeric"));

        ArgumentCaptor<String> traceInputCaptor = ArgumentCaptor.forClass(String.class);
        verify(mekoGateway).recordTrace(
                eq("farmer-dp-test"),
                eq("farm-a1b2c3d4e5f67890"),
                eq("Farmer-Assistant-QA"),
                traceInputCaptor.capture(),
                any());
        String recordedInput = traceInputCaptor.getValue();
        assertFalse(recordedInput.contains("eyJhbGciOiJIUzI1NiJ9"));
        assertTrue(recordedInput.contains("[REDACTED_TOKEN]"));
    }

    private void stubSampleAnalytics(UUID userId) {
        when(farmerIntelligenceService.getOverview(userId)).thenReturn(new FarmerIntelligenceOverviewResponse(
                ApprovalStatus.APPROVED,
                "Deccan Valley",
                Instant.now(),
                new InventorySummary(2, 2, 0, 0, new BigDecimal("30.00"), 1, 1, 0, 0),
                new OrderSummary(4, 1, 0, 3, 0),
                new RevenueSummary(new BigDecimal("450.00"), new BigDecimal("100.00"),
                        new BigDecimal("550.00"), BigDecimal.ZERO, BigDecimal.ZERO, 4),
                List.of(new BestProductSummary(UUID.randomUUID(), "Organic Turmeric", MeasurementUnit.KG,
                        new BigDecimal("4.00"), ApprovalStatus.APPROVED, 3, new BigDecimal("9.00"),
                        new BigDecimal("450.00"), new BigDecimal("450.00"))),
                List.of(),
                true,
                true));

        when(farmerIntelligenceService.getInventoryInsights(userId, 30)).thenReturn(new FarmerInventoryInsightResponse(
                30,
                Instant.now(),
                new InventoryHealthSummary(2, 1, 1, 0, 0, 0, 1),
                List.of(),
                new InventoryMovementTrend(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false, List.of()),
                List.of()));

        when(farmerIntelligenceService.getSalesAnalytics(userId, 30)).thenReturn(new FarmerSalesAnalyticsResponse(
                30,
                Instant.now(),
                new SalesTotals(4, 3, 4, 0, 0, new BigDecimal("450.00"), new BigDecimal("550.00"),
                        BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("137.50")),
                new TrendAssessment(true, TrendDirection.UP, TrendDirection.STEADY, "Positive momentum."),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
    }
}
