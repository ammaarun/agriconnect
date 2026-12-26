package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.dto.CategoryDemandSignalResponse;
import com.agriconnect.backend.dto.ContextBridgeReportResponse;
import com.agriconnect.backend.dto.FarmerDemandInsightsResponse;
import com.agriconnect.backend.dto.MekoArtifactSummaryResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MekoContextArtifact;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactType;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.ContextBridgeService;
import com.agriconnect.backend.service.ContextIdentityService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.MekoArtifactLifecycleService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Mediates approved, sanitized agricultural demand & supply context between Consumer and Farmer Meko datapacks
 * with idempotent KB publishing, conversation tracking, and stale artifact expiry.
 */
@Service
public class ContextBridgeServiceImpl implements ContextBridgeService {

    private static final Logger log = LoggerFactory.getLogger(ContextBridgeServiceImpl.class);
    private static final String BRIDGE_AGENT_ID = "agriconnect-context-bridge";
    private static final String FARMER_AGENT_ID = "agriconnect-farmer-agent";
    private static final String SCHEMA_VERSION = "2.0";
    private static final String SUMMARY_MEMORY_KEY = "demand-bridge-summary:active";
    private static final String SUPPLY_ADVISORY_KEY = "consumer-supply-advisory:active";
    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("10");

    private final DemandAggregationService demandAggregationService;
    private final PiiSanitizerService piiSanitizerService;
    private final MekoGateway mekoGateway;
    private final FarmerProfileRepository farmerProfileRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final ProductRepository productRepository;
    private final MekoArtifactLifecycleService artifactLifecycleService;
    private final ContextIdentityService contextIdentityService;
    private final String configuredConsumerDatapackId;
    private final String configuredFarmerDatapackId;
    private final int bridgeTtlDays;

    @Autowired
    public ContextBridgeServiceImpl(
            DemandAggregationService demandAggregationService,
            PiiSanitizerService piiSanitizerService,
            MekoGateway mekoGateway,
            FarmerProfileRepository farmerProfileRepository,
            MekoContextLinkRepository contextLinkRepository,
            ProductRepository productRepository,
            MekoArtifactLifecycleService artifactLifecycleService,
            ContextIdentityService contextIdentityService,
            @Value("${app.meko.consumer-datapack-id:}") String configuredConsumerDatapackId,
            @Value("${app.meko.farmer-datapack-id:}") String configuredFarmerDatapackId,
            @Value("${app.meko.lifecycle.bridge-ttl-days:7}") int bridgeTtlDays) {
        this.demandAggregationService = demandAggregationService;
        this.piiSanitizerService = piiSanitizerService;
        this.mekoGateway = mekoGateway;
        this.farmerProfileRepository = farmerProfileRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.productRepository = productRepository;
        this.artifactLifecycleService = artifactLifecycleService;
        this.contextIdentityService = contextIdentityService;
        this.configuredConsumerDatapackId = configuredConsumerDatapackId != null ? configuredConsumerDatapackId.trim() : "";
        this.configuredFarmerDatapackId = configuredFarmerDatapackId != null ? configuredFarmerDatapackId.trim() : "";
        this.bridgeTtlDays = Math.max(1, bridgeTtlDays);
    }

    @Override
    @Transactional(readOnly = true)
    public ContextBridgeReportResponse previewDemandBridge() {
        DemandAggregationService.DemandSnapshot snapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        PiiSanitizerService.SanitizationResult cleanCheck =
                piiSanitizerService.sanitizeWithReport(snapshot.sanitizedMarkdownBrief());
        String checksum = contextIdentityService.sha256Hex(cleanCheck.sanitizedText());

        String consumerDp = resolveConsumerDatapackId();
        String farmerDp = resolveFarmerDatapackId(null);

        List<String> kbHighlights = List.of();
        if (mekoGateway.isConfigured() && !farmerDp.isBlank()) {
            try {
                MekoGateway.MekoContextSearchResult ctx = mekoGateway.contextSearch(
                        farmerDp, BRIDGE_AGENT_ID, "Consumer Demand Brief category organic restock", "auto", 5);
                if (ctx != null) {
                    kbHighlights = ctx.allTexts();
                }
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
                "Aggregated at category/farming-type level with k-anonymity; zero consumer or single-farm identifiers.",
                snapshot.signals(),
                snapshot.topSearchTopics(),
                kbHighlights,
                cleanCheck.sanitizedText(),
                "PREVIEW_ONLY",
                "",
                false,
                false,
                checksum
        );
    }

    @Override
    @Transactional
    public ContextBridgeReportResponse publishApprovedDemandBridge(UUID adminUserId) {
        DemandAggregationService.DemandSnapshot snapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        PiiSanitizerService.SanitizationResult sanitizedBrief =
                piiSanitizerService.sanitizeWithReport(snapshot.sanitizedMarkdownBrief());
        String briefChecksum = contextIdentityService.sha256Hex(sanitizedBrief.sanitizedText());

        String consumerDp = resolveConsumerDatapackId();
        String farmerDp = resolveFarmerDatapackId(null);

        String uploadStatus = !mekoGateway.isConfigured()
                ? "MEKO_NOT_CONFIGURED"
                : "FARMER_DATAPACK_UNCONFIGURED";
        String documentKey = "";
        boolean publishSucceeded = false;
        boolean idempotentReuse = false;
        String privacyNote = "Aggregated and sanitized; Meko Knowledge Base publish was not executed.";
        List<String> highlights = new ArrayList<>();

        if (mekoGateway.isConfigured() && !farmerDp.isBlank()) {
            Instant now = Instant.now();
            Instant expiresAt = now.plus(bridgeTtlDays, ChronoUnit.DAYS);
            LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
            String filename = "agriconnect-demand-brief-v2-" + todayUtc + ".md";

            Optional<MekoContextArtifact> activeBrief = artifactLifecycleService.findActiveArtifact(
                    MekoArtifactScope.SHARED_BRIDGE, farmerDp, BRIDGE_AGENT_ID, MekoArtifactType.KB_DOCUMENT, filename);
            if (activeBrief.isPresent()
                    && briefChecksum.equals(activeBrief.get().getContentChecksum())
                    && activeBrief.get().getExpiresAt().isAfter(now)) {
                MekoContextArtifact current = activeBrief.get();
                return new ContextBridgeReportResponse(
                        consumerDp,
                        farmerDp,
                        true,
                        sanitizedBrief.clean(),
                        sanitizedBrief.redactionCount(),
                        "Canonical demand brief unchanged; reused active Meko Knowledge Base artifact idempotently.",
                        snapshot.signals(),
                        snapshot.topSearchTopics(),
                        List.of("Reused active KB brief (" + filename + ")"),
                        sanitizedBrief.sanitizedText(),
                        "ALREADY_CURRENT_IDEMPOTENT",
                        current.getExternalId() != null ? current.getExternalId() : filename,
                        true,
                        true,
                        briefChecksum
                );
            }

            try {
                String preferredConvId = activeBrief.map(MekoContextArtifact::getConversationId).orElse(null);
                MekoGateway.MekoKbUploadResult kbResult = mekoGateway.uploadKnowledgeBaseMarkdownTracked(
                        farmerDp, BRIDGE_AGENT_ID, preferredConvId, filename, sanitizedBrief.sanitizedText());

                uploadStatus = kbResult != null && kbResult.state() != null && !kbResult.state().isBlank()
                        ? kbResult.state() : "MEKO_PUBLISH_FAILED";
                documentKey = kbResult != null && kbResult.documentKey() != null ? kbResult.documentKey() : "";

                if (!"EMPTY".equals(uploadStatus)
                        && !"SKIPPED".equals(uploadStatus)
                        && !"MEKO_PUBLISH_FAILED".equals(uploadStatus)) {
                    String externalDocId = (kbResult.documentId() != null && !kbResult.documentId().isBlank())
                            ? kbResult.documentId()
                            : documentKey;
                    String usedConvId = kbResult.conversationId();

                    artifactLifecycleService.markSupersededExcept(
                            MekoArtifactScope.SHARED_BRIDGE, farmerDp, BRIDGE_AGENT_ID, MekoArtifactType.KB_DOCUMENT, filename);
                    artifactLifecycleService.recordActiveArtifact(
                            MekoArtifactScope.SHARED_BRIDGE,
                            adminUserId,
                            null,
                            farmerDp,
                            BRIDGE_AGENT_ID,
                            usedConvId,
                            MekoArtifactType.KB_DOCUMENT,
                            filename,
                            externalDocId,
                            SCHEMA_VERSION,
                            briefChecksum,
                            expiresAt);

                    String summaryNote = piiSanitizerService.sanitize(
                            buildCompactSummaryNote(snapshot.signals(), snapshot.topSearchTopics()));
                    upsertBridgeMemory(
                            adminUserId,
                            farmerDp,
                            SUMMARY_MEMORY_KEY,
                            summaryNote,
                            Map.of("kind", "approved_demand_bridge", "schemaVersion", SCHEMA_VERSION,
                                    "date", todayUtc.toString(), "expiresAt", expiresAt.toString()),
                            expiresAt);

                    mekoGateway.recordTrace(
                            farmerDp,
                            BRIDGE_AGENT_ID,
                            "Context-Bridge-Publish",
                            "Sanitized marketplace demand aggregation (" + snapshot.signals().size() + " signals)",
                            "Published approved brief v2 to Farmer Meko datapack (" + uploadStatus + ")");
                    highlights.add(summaryNote);

                    if (!consumerDp.isBlank()) {
                        String supplyBrief = piiSanitizerService.sanitize(
                                buildSupplyAvailabilityNote(snapshot.signals()));
                        upsertBridgeMemory(
                                adminUserId,
                                consumerDp,
                                SUPPLY_ADVISORY_KEY,
                                supplyBrief,
                                Map.of("kind", "approved_supply_context", "schemaVersion", SCHEMA_VERSION,
                                        "date", todayUtc.toString(), "expiresAt", expiresAt.toString()),
                                expiresAt);
                    }

                    artifactLifecycleService.reconcileAndExpireStaleArtifacts(false);
                    publishSucceeded = true;
                    privacyNote = "Approved, k-anonymity checked, and published to Meko Knowledge Base & Memory (v2).";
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
                publishSucceeded,
                idempotentReuse,
                briefChecksum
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
                        "knowledge_base",
                        6);
                if (ctx != null) {
                    connected = true;
                    kbHits = ctx.knowledgeBaseHits().stream()
                            .map(MekoGateway.MekoContextHit::text)
                            .toList();
                    memHits = ctx.memoryHits().stream()
                            .map(MekoGateway.MekoContextHit::text)
                            .toList();
                }

                if (kbHits.isEmpty()) {
                    List<MekoGateway.MekoContextHit> searched = mekoGateway.searchKnowledgeBase(
                            farmerDp, FARMER_AGENT_ID, "consumer demand brief category", 5);
                    if (searched != null) {
                        kbHits = searched.stream()
                                .map(MekoGateway.MekoContextHit::text)
                                .toList();
                    }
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

    @Override
    @Transactional(readOnly = true)
    public List<MekoArtifactSummaryResponse> listBridgeArtifacts() {
        return artifactLifecycleService.listArtifacts(MekoArtifactScope.SHARED_BRIDGE);
    }

    @Override
    @Transactional
    public ArtifactReconcileReportResponse expireStaleBridgeArtifacts() {
        return artifactLifecycleService.reconcileAndExpireStaleArtifacts(true);
    }

    private void upsertBridgeMemory(UUID adminUserId,
                                    String datapackId,
                                    String artifactKey,
                                    String text,
                                    Map<String, Object> metadata,
                                    Instant expiresAt) {
        String checksum = contextIdentityService.sha256Hex(text);
        Optional<MekoContextArtifact> active = artifactLifecycleService.findActiveArtifact(
                MekoArtifactScope.SHARED_BRIDGE, datapackId, BRIDGE_AGENT_ID, MekoArtifactType.MEMORY, artifactKey);

        if (active.isPresent()) {
            MekoContextArtifact existing = active.get();
            if (checksum.equals(existing.getContentChecksum()) && existing.getExpiresAt().isAfter(Instant.now())) {
                return;
            }
            if (existing.getExternalId() != null && !existing.getExternalId().isBlank()) {
                try {
                    MekoGateway.MekoMemoryMutationResult updated = mekoGateway.updateMemory(
                            datapackId, BRIDGE_AGENT_ID, existing.getConversationId(), existing.getExternalId(), text);
                    String convId = updated != null ? updated.conversationId() : existing.getConversationId();
                    artifactLifecycleService.updateActiveArtifactContent(existing, convId, checksum, expiresAt);
                    return;
                } catch (Exception ex) {
                    log.debug("In-place Meko memory_update fell back to addMemoryTracked: {}", ex.getMessage());
                }
            }
        }

        String preferredConvId = active.map(MekoContextArtifact::getConversationId).orElse(null);
        MekoGateway.MekoMemoryMutationResult created = mekoGateway.addMemoryTracked(
                datapackId, BRIDGE_AGENT_ID, preferredConvId, text, metadata);
        String extId = created != null ? created.memoryId() : "";
        String convId = created != null ? created.conversationId() : preferredConvId;

        artifactLifecycleService.recordActiveArtifact(
                MekoArtifactScope.SHARED_BRIDGE,
                adminUserId,
                null,
                datapackId,
                BRIDGE_AGENT_ID,
                convId,
                MekoArtifactType.MEMORY,
                artifactKey,
                extId,
                SCHEMA_VERSION,
                checksum,
                expiresAt);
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
        List<CategoryDemandSignalResponse> visible = signals.stream()
                .filter(s -> !s.privacySuppressed())
                .toList();
        if (visible.isEmpty()) {
            return "Approved Demand Bridge Summary: Insufficient distinct-contributor signals above privacy threshold yet; search topics: "
                    + (topics.isEmpty() ? "none above threshold" : String.join(", ", topics));
        }
        String topCategories = visible.stream()
                .limit(3)
                .map(s -> s.categoryName() + " (" + s.farmingType() + ", " + s.demandStrength() + " demand)")
                .reduce((a, b) -> a + "; " + b)
                .orElse("");
        return "Approved Demand Bridge Summary: Top consumer interest in " + topCategories
                + (topics.isEmpty() ? "" : " | Search trends: " + String.join(", ", topics));
    }

    private String buildSupplyAvailabilityNote(List<CategoryDemandSignalResponse> signals) {
        String activeCats = signals.stream()
                .filter(s -> !s.privacySuppressed() && s.activeProductCount() > 0)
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
        signals.stream()
                .filter(s -> !s.privacySuppressed())
                .limit(3)
                .forEach(s -> actions.add(s.categoryName() + " (" + s.farmingType() + "): " + s.recommendation()));
        if (!kbHits.isEmpty()) {
            actions.add("Meko Knowledge Base context retrieved (" + kbHits.size() + " bridged passage(s)) for campaign targeting.");
        }
        return actions;
    }
}
