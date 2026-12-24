package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CategoryDemandSignalResponse;
import com.agriconnect.backend.dto.ContextBridgeReportResponse;
import com.agriconnect.backend.dto.FarmerDemandInsightsResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.ContextBridgeService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Mediates approved, sanitized agricultural demand & supply context between Consumer and Farmer Meko datapacks.
 */
@Service
public class ContextBridgeServiceImpl implements ContextBridgeService {

    private static final Logger log = LoggerFactory.getLogger(ContextBridgeServiceImpl.class);
    private static final String BRIDGE_AGENT_ID = "agriconnect-context-bridge";
    private static final String FARMER_AGENT_ID = "agriconnect-farmer-agent";
    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("10");

    private final DemandAggregationService demandAggregationService;
    private final PiiSanitizerService piiSanitizerService;
    private final MekoGateway mekoGateway;
    private final FarmerProfileRepository farmerProfileRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final ProductRepository productRepository;
    private final String configuredConsumerDatapackId;
    private final String configuredFarmerDatapackId;

    public ContextBridgeServiceImpl(
            DemandAggregationService demandAggregationService,
            PiiSanitizerService piiSanitizerService,
            MekoGateway mekoGateway,
            FarmerProfileRepository farmerProfileRepository,
            MekoContextLinkRepository contextLinkRepository,
            ProductRepository productRepository,
            @Value("${app.meko.consumer-datapack-id:}") String configuredConsumerDatapackId,
            @Value("${app.meko.farmer-datapack-id:}") String configuredFarmerDatapackId) {
        this.demandAggregationService = demandAggregationService;
        this.piiSanitizerService = piiSanitizerService;
        this.mekoGateway = mekoGateway;
        this.farmerProfileRepository = farmerProfileRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.productRepository = productRepository;
        this.configuredConsumerDatapackId = configuredConsumerDatapackId != null ? configuredConsumerDatapackId.trim() : "";
        this.configuredFarmerDatapackId = configuredFarmerDatapackId != null ? configuredFarmerDatapackId.trim() : "";
    }

    @Override
    @Transactional(readOnly = true)
    public ContextBridgeReportResponse previewDemandBridge() {
        DemandAggregationService.DemandSnapshot snapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        PiiSanitizerService.SanitizationResult cleanCheck =
                piiSanitizerService.sanitizeWithReport(snapshot.sanitizedMarkdownBrief());

        String consumerDp = resolveConsumerDatapackId();
        String farmerDp = resolveFarmerDatapackId(null);

        List<String> kbHighlights = List.of();
        if (mekoGateway.isConfigured() && !farmerDp.isBlank()) {
            try {
                MekoGateway.MekoContextSearchResult ctx = mekoGateway.contextSearch(
                        farmerDp, BRIDGE_AGENT_ID, "Consumer Demand Brief category organic restock", "auto", 5);
                kbHighlights = ctx.allTexts();
            } catch (Exception ex) {
                log.debug("Meko preview contextSearch skipped: {}", ex.getMessage());
            }
        }

        return new ContextBridgeReportResponse(
                consumerDp,
                farmerDp,
                mekoGateway.isConfigured(),
                cleanCheck.clean(),
                cleanCheck.redactionCount(),
                "Aggregated at category/farming-type level; zero consumer names, emails, phones, or addresses.",
                snapshot.signals(),
                snapshot.topSearchTopics(),
                kbHighlights,
                cleanCheck.sanitizedText(),
                "PREVIEW_ONLY",
                ""
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ContextBridgeReportResponse publishApprovedDemandBridge(UUID adminUserId) {
        DemandAggregationService.DemandSnapshot snapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        PiiSanitizerService.SanitizationResult sanitizedBrief =
                piiSanitizerService.sanitizeWithReport(snapshot.sanitizedMarkdownBrief());

        String consumerDp = resolveConsumerDatapackId();
        String farmerDp = resolveFarmerDatapackId(null);

        String uploadStatus = !mekoGateway.isConfigured()
                ? "MEKO_NOT_CONFIGURED"
                : "FARMER_DATAPACK_UNCONFIGURED";
        String documentKey = "";
        boolean publishSucceeded = false;
        String privacyNote = "Aggregated and sanitized; Meko Knowledge Base publish was not executed.";
        List<String> highlights = new ArrayList<>();

        if (mekoGateway.isConfigured() && !farmerDp.isBlank()) {
            try {
                String filename = "agriconnect-demand-brief-" + LocalDate.now() + ".md";
                MekoGateway.MekoKbUploadResult kbResult = mekoGateway.uploadKnowledgeBaseMarkdown(
                        farmerDp, BRIDGE_AGENT_ID, filename, sanitizedBrief.sanitizedText());
                uploadStatus = kbResult.state() != null && !kbResult.state().isBlank()
                        ? kbResult.state() : "MEKO_PUBLISH_FAILED";
                documentKey = kbResult.documentKey() != null ? kbResult.documentKey() : "";

                if (!"EMPTY".equals(uploadStatus) && !"SKIPPED".equals(uploadStatus) && !"MEKO_PUBLISH_FAILED".equals(uploadStatus)) {
                    String summaryNote = buildCompactSummaryNote(snapshot.signals(), snapshot.topSearchTopics());
                    String sanitizedSummary = piiSanitizerService.sanitize(summaryNote);
                    mekoGateway.addMemory(
                            farmerDp,
                            BRIDGE_AGENT_ID,
                            sanitizedSummary,
                            Map.of("kind", "approved_demand_bridge", "date", LocalDate.now().toString()));
                    mekoGateway.recordTrace(
                            farmerDp,
                            BRIDGE_AGENT_ID,
                            "Context-Bridge-Publish",
                            "Sanitized marketplace demand aggregation (" + snapshot.signals().size() + " signals)",
                            "Published approved brief to Farmer Meko datapack (" + uploadStatus + ")");
                    highlights.add(sanitizedSummary);

                    if (!consumerDp.isBlank()) {
                        String supplyBrief = piiSanitizerService.sanitize(buildSupplyAvailabilityNote(snapshot.signals()));
                        mekoGateway.addMemory(
                                consumerDp,
                                BRIDGE_AGENT_ID,
                                supplyBrief,
                                Map.of("kind", "approved_supply_context", "date", LocalDate.now().toString()));
                    }
                    publishSucceeded = true;
                    privacyNote = "Approved and sanitized before publishing to Meko Knowledge Base & Memory.";
                }
            } catch (Exception ex) {
                log.warn("Meko KB context publish failed: {}", ex.getMessage());
                uploadStatus = "MEKO_PUBLISH_FAILED";
                publishSucceeded = false;
                privacyNote = "Sanitized brief generated locally, but Meko Knowledge Base publish failed: " + ex.getMessage();
            }
        }

        return new ContextBridgeReportResponse(
                consumerDp,
                farmerDp,
                mekoGateway.isConfigured(),
                sanitizedBrief.clean(),
                sanitizedBrief.redactionCount(),
                privacyNote,
                snapshot.signals(),
                snapshot.topSearchTopics(),
                highlights,
                sanitizedBrief.sanitizedText(),
                uploadStatus,
                documentKey,
                publishSucceeded
        );
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerDemandInsightsResponse getFarmerDemandInsights(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));

        DemandAggregationService.DemandSnapshot snapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        String farmerDp = resolveFarmerDatapackId(farmer);

        List<String> kbHits = List.of();
        List<String> memHits = List.of();
        boolean connected = false;

        if (mekoGateway.isConfigured() && !farmerDp.isBlank()) {
            try {
                MekoGateway.MekoContextSearchResult ctx = mekoGateway.contextSearch(
                        farmerDp,
                        FARMER_AGENT_ID,
                        "consumer demand organic produce restock category wishlist",
                        "auto",
                        6);
                connected = true;
                kbHits = ctx.knowledgeBaseHits().stream()
                        .map(MekoGateway.MekoContextHit::text)
                        .toList();
                memHits = ctx.memoryHits().stream()
                        .map(MekoGateway.MekoContextHit::text)
                        .toList();

                if (kbHits.isEmpty()) {
                    kbHits = mekoGateway.searchKnowledgeBase(
                                    farmerDp, FARMER_AGENT_ID, "consumer demand brief category", 5)
                            .stream()
                            .map(MekoGateway.MekoContextHit::text)
                            .toList();
                }
            } catch (Exception ex) {
                log.debug("Meko farmer demand contextSearch fallback: {}", ex.getMessage());
            }
        }

        List<String> lowStockAlerts = productRepository
                .findTop5ByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqualOrderByAvailableQuantityAsc(
                        farmer.getId(), LOW_STOCK_THRESHOLD)
                .stream()
                .map(p -> p.getName() + " (" + p.getAvailableQuantity() + " " + p.getUnit() + " remaining)")
                .toList();

        List<String> actions = buildFarmerActions(snapshot.signals(), lowStockAlerts, kbHits);

        return new FarmerDemandInsightsResponse(
                farmerDp,
                mekoGateway.isConfigured(),
                connected,
                kbHits,
                memHits,
                snapshot.signals(),
                snapshot.topSearchTopics(),
                lowStockAlerts,
                actions,
                true
        );
    }

    private String resolveConsumerDatapackId() {
        if (!configuredConsumerDatapackId.isBlank()) {
            return configuredConsumerDatapackId;
        }
        return contextLinkRepository.findAll().stream()
                .filter(l -> l.getContextScope() == MekoContextScope.CONSUMER_ASSISTANT)
                .map(MekoContextLink::getDatapackId)
                .findFirst()
                .orElse("");
    }

    private String resolveFarmerDatapackId(FarmerProfile farmer) {
        if (!configuredFarmerDatapackId.isBlank()) {
            return configuredFarmerDatapackId;
        }
        if (farmer != null) {
            Optional<MekoContextLink> own = contextLinkRepository.findByUserIdAndContextScope(
                    farmer.getUser().getId(), MekoContextScope.FARM_MARKETING);
            if (own.isPresent()) {
                return own.get().getDatapackId();
            }
        }
        return contextLinkRepository.findAll().stream()
                .filter(l -> l.getContextScope() == MekoContextScope.FARM_MARKETING)
                .map(MekoContextLink::getDatapackId)
                .findFirst()
                .orElse("");
    }

    private String buildCompactSummaryNote(List<CategoryDemandSignalResponse> signals, List<String> topics) {
        if (signals.isEmpty()) {
            return "Approved Demand Bridge Summary: Marketplace has zero completed demand rows yet; monitor anonymized search topics: "
                    + (topics.isEmpty() ? "none yet" : String.join(", ", topics));
        }
        String topCategories = signals.stream()
                .limit(3)
                .map(s -> s.categoryName() + " (" + s.farmingType() + ", " + s.demandStrength() + " demand)")
                .reduce((a, b) -> a + "; " + b)
                .orElse("");
        return "Approved Demand Bridge Summary: Top consumer interest in " + topCategories
                + (topics.isEmpty() ? "" : " | Search trends: " + String.join(", ", topics));
    }

    private String buildSupplyAvailabilityNote(List<CategoryDemandSignalResponse> signals) {
        String activeCats = signals.stream()
                .filter(s -> s.activeProductCount() > 0)
                .limit(4)
                .map(s -> s.categoryName() + " (" + s.farmingType() + ", " + s.activeProductCount() + " listings)")
                .reduce((a, b) -> a + "; " + b)
                .orElse("Fresh seasonal categories available");
        return "Approved Marketplace Supply Context: Verified active categories currently stocked include " + activeCats;
    }

    private List<String> buildFarmerActions(List<CategoryDemandSignalResponse> signals,
                                            List<String> lowStockAlerts,
                                            List<String> kbHits) {
        List<String> actions = new ArrayList<>();
        if (!lowStockAlerts.isEmpty()) {
            actions.add("Restock priority: " + String.join(", ", lowStockAlerts));
        }
        signals.stream().limit(3).forEach(s ->
                actions.add(s.categoryName() + " (" + s.farmingType() + "): " + s.recommendation()));
        if (!kbHits.isEmpty()) {
            actions.add("Meko Knowledge Base context retrieved (" + kbHits.size() + " bridged passage(s)) for campaign targeting.");
        }
        return actions;
    }
}
