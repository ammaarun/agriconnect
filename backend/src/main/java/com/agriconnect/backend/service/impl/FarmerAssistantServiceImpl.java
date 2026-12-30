package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CategoryDemandSignalResponse;
import com.agriconnect.backend.dto.FarmerAssistantQueryRequest;
import com.agriconnect.backend.dto.FarmerAssistantResponse;
import com.agriconnect.backend.dto.FarmerContextResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse;
import com.agriconnect.backend.dto.FarmerIntelligenceOverviewResponse.BestProductSummary;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.InventoryAlert;
import com.agriconnect.backend.dto.FarmerInventoryInsightResponse.ProductInventoryInsight;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse;
import com.agriconnect.backend.dto.FarmerSalesAnalyticsResponse.SlowMovingProductInsight;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductImageRepository.ProductImageCountRow;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.ContextIdentityService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.FarmerAssistantService;
import com.agriconnect.backend.service.FarmerIntelligenceService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import com.agriconnect.backend.service.UserContextService;
import com.agriconnect.backend.util.PromptSafetySupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Advisory Farmer AI Assistant backed by farmer-isolated PostgreSQL analytics,
 * existing Meko FARM_MARKETING context, PII sanitization, and optional Gemini synthesis
 * with deterministic fallback. Database connections are released before external calls.
 */
@Service
public class FarmerAssistantServiceImpl implements FarmerAssistantService {

    private static final Logger log = LoggerFactory.getLogger(FarmerAssistantServiceImpl.class);
    private static final String RESEARCH_AGENT_ID = "agriconnect-research-agent";
    private static final int DEFAULT_WINDOW_DAYS = 30;
    private static final int MIN_DESCRIPTION_LENGTH = 30;

    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final FarmerIntelligenceService farmerIntelligenceService;
    private final DemandAggregationService demandAggregationService;
    private final UserContextService userContextService;
    private final ContextIdentityService contextIdentityService;
    private final MekoGateway mekoGateway;
    private final GeminiAdvisoryClient geminiClient;
    private final PiiSanitizerService piiSanitizerService;
    private final String configuredFarmerDatapackId;
    private final TransactionOperations readTx;
    private final Clock clock;

    private record FarmerSnapshot(
            String farmName,
            String coarseRegion,
            ApprovalStatus approvalStatus,
            String datapackId,
            String scopedAgentKey,
            FarmerIntelligenceOverviewResponse overview,
            FarmerInventoryInsightResponse inventory,
            FarmerSalesAnalyticsResponse sales,
            FarmerContextResponse farmContext,
            DemandAggregationService.DemandSnapshot demandSnapshot,
            List<String> listingImprovementHints
    ) {
    }

    @Autowired
    public FarmerAssistantServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            MekoContextLinkRepository contextLinkRepository,
            FarmerIntelligenceService farmerIntelligenceService,
            DemandAggregationService demandAggregationService,
            UserContextService userContextService,
            ContextIdentityService contextIdentityService,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            PlatformTransactionManager transactionManager,
            @Value("${app.meko.farmer-datapack-id:}") String configuredFarmerDatapackId) {
        this(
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
                piiSanitizerService,
                buildReadTemplate(transactionManager),
                configuredFarmerDatapackId,
                Clock.systemUTC());
    }

    public FarmerAssistantServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            MekoContextLinkRepository contextLinkRepository,
            FarmerIntelligenceService farmerIntelligenceService,
            DemandAggregationService demandAggregationService,
            UserContextService userContextService,
            ContextIdentityService contextIdentityService,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            TransactionOperations readTx,
            String configuredFarmerDatapackId,
            Clock clock) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.farmerIntelligenceService = farmerIntelligenceService;
        this.demandAggregationService = demandAggregationService;
        this.userContextService = userContextService;
        this.contextIdentityService = contextIdentityService;
        this.mekoGateway = mekoGateway;
        this.geminiClient = geminiClient;
        this.piiSanitizerService = piiSanitizerService;
        this.readTx = readTx != null ? readTx : TransactionOperations.withoutTransaction();
        this.configuredFarmerDatapackId = configuredFarmerDatapackId != null
                ? configuredFarmerDatapackId.trim() : "";
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    public FarmerAssistantResponse ask(UUID farmerUserId, FarmerAssistantQueryRequest request) {
        Instant now = Instant.now(clock);
        String cleanPrompt = PromptSafetySupport.cleanUserInput(request.prompt(), 500);
        String sanitizedPrompt = piiSanitizerService.sanitize(cleanPrompt);
        String cleanFocus = PromptSafetySupport.cleanUserInput(request.focusArea(), 80);

        // Step 1: Load scoped farmer analytics and close read transaction before any HTTP calls.
        FarmerSnapshot snapshot = readTx.execute(status -> loadFarmerSnapshot(farmerUserId));
        if (snapshot == null) {
            throw new ResourceNotFoundException("Farmer profile not found");
        }

        if (PromptSafetySupport.containsPromptInjection(cleanPrompt)) {
            return new FarmerAssistantResponse(
                    "I can only answer advisory questions about your own farm's inventory, verified sales, "
                            + "listings, and anonymized marketplace demand. Requests for system internals or other farms' data are not permitted.",
                    snapshot.datapackId().isBlank() ? "postgres-fallback" : snapshot.datapackId(),
                    snapshot.scopedAgentKey(),
                    false,
                    false,
                    List.of("Strict farmer isolation enforced (" + snapshot.scopedAgentKey() + ")"),
                    List.of("Ask about your best-selling products, low-stock items, sales trends, or listing improvements."),
                    true,
                    now
            );
        }

        // Step 2: Query existing Meko FARM_MARKETING context + KB demand briefs with graceful fallback.
        List<String> mekoHits = new ArrayList<>();
        boolean mekoConnected = false;
        if (!snapshot.datapackId().isBlank() && mekoGateway != null && mekoGateway.isConfigured()) {
            try {
                MekoGateway.MekoContextSearchResult ctxResult = mekoGateway.contextSearch(
                        snapshot.datapackId(),
                        snapshot.scopedAgentKey(),
                        "farmer assistant inventory sales demand " + sanitizedPrompt,
                        "auto",
                        4);
                if (ctxResult != null) {
                    mekoConnected = true;
                    ctxResult.allTexts().stream().limit(4).forEach(mekoHits::add);
                }
                if (mekoHits.isEmpty() && (snapshot.farmContext() == null || snapshot.farmContext().autoApplyDemandBrief())) {
                    List<MekoGateway.MekoContextHit> kb = mekoGateway.searchKnowledgeBase(
                            snapshot.datapackId(), RESEARCH_AGENT_ID, "consumer demand brief category", 3);
                    if (kb != null && !kb.isEmpty()) {
                        mekoConnected = true;
                        kb.stream().map(MekoGateway.MekoContextHit::text).forEach(mekoHits::add);
                    }
                }
            } catch (Exception ex) {
                log.warn("Farmer assistant Meko retrieval fallback to PostgreSQL snapshot: {}", ex.getMessage());
            }
        }

        List<String> citedSignals = buildCitedSignals(snapshot, mekoHits);
        List<String> recommendedActions = buildRecommendedActions(snapshot);

        // Step 3: Optional Gemini synthesis grounded strictly in sanitized farmer metrics & Meko context.
        Optional<String> geminiAnswer = Optional.empty();
        if (geminiClient != null && geminiClient.isConfigured()) {
            String groundedPrompt = buildGroundedPrompt(sanitizedPrompt, cleanFocus, snapshot, mekoHits);
            geminiAnswer = geminiClient.generateText(groundedPrompt)
                    .map(piiSanitizerService::sanitize)
                    .filter(text -> !PromptSafetySupport.containsUnverifiedClaim(text, false));
        }

        String finalAnswer = geminiAnswer.orElseGet(
                () -> buildDeterministicAnswer(sanitizedPrompt, cleanFocus, snapshot, mekoHits));

        // Step 4: Record sanitized trace in farmer-isolated Meko namespace (never store PII or secrets).
        if (mekoConnected && !snapshot.datapackId().isBlank()) {
            try {
                mekoGateway.recordTrace(
                        snapshot.datapackId(),
                        snapshot.scopedAgentKey(),
                        "Farmer-Assistant-QA",
                        piiSanitizerService.sanitize(sanitizedPrompt),
                        piiSanitizerService.sanitize(truncate(finalAnswer, 280)));
            } catch (Exception ex) {
                log.debug("Farmer assistant Meko trace skipped: {}", ex.getMessage());
            }
        }

        return new FarmerAssistantResponse(
                finalAnswer,
                snapshot.datapackId().isBlank() ? "postgres-fallback" : snapshot.datapackId(),
                snapshot.scopedAgentKey(),
                mekoConnected,
                geminiAnswer.isPresent(),
                citedSignals,
                recommendedActions,
                true,
                now
        );
    }

    private FarmerSnapshot loadFarmerSnapshot(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));

        FarmerIntelligenceOverviewResponse overview = farmerIntelligenceService.getOverview(farmerUserId);
        FarmerInventoryInsightResponse inventory = farmerIntelligenceService.getInventoryInsights(
                farmerUserId, DEFAULT_WINDOW_DAYS);
        FarmerSalesAnalyticsResponse sales = farmerIntelligenceService.getSalesAnalytics(
                farmerUserId, DEFAULT_WINDOW_DAYS);

        FarmerContextResponse farmContext = userContextService != null
                ? userContextService.getFarmerContext(farmerUserId) : null;
        String scopedAgentKey = resolveScopedAgentKey(farmerUserId);
        String datapackId = resolveFarmerDatapackId(farmerUserId);
        DemandAggregationService.DemandSnapshot demandSnapshot = demandAggregationService != null
                ? demandAggregationService.buildAnonymizedDemandSnapshot()
                : new DemandAggregationService.DemandSnapshot(List.of(), List.of(), "");

        List<String> listingHints = buildListingImprovementHints(farmer.getId());
        String coarseRegion = (farmer.getState() != null && !farmer.getState().isBlank())
                ? farmer.getState().trim() : "India";

        return new FarmerSnapshot(
                farmer.getFarmName(),
                coarseRegion,
                farmer.getApprovalStatus(),
                datapackId,
                scopedAgentKey,
                overview,
                inventory,
                sales,
                farmContext,
                demandSnapshot,
                listingHints
        );
    }

    private List<String> buildListingImprovementHints(UUID farmerId) {
        List<Product> activeProducts = productRepository.findByFarmerIdAndActiveTrueOrderByAvailableQuantityAscNameAsc(farmerId);
        if (activeProducts.isEmpty()) {
            return List.of("No active listings yet. Create your first product with a clear description and photos.");
        }

        List<UUID> productIds = activeProducts.stream().map(Product::getId).toList();
        Map<UUID, Long> imageCounts = new HashMap<>();
        for (ProductImageCountRow row : productImageRepository.countImagesByProductIds(productIds)) {
            imageCounts.put(row.getProductId(), row.getImageCount());
        }

        List<String> hints = new ArrayList<>();
        for (Product p : activeProducts) {
            long images = imageCounts.getOrDefault(p.getId(), 0L);
            String desc = p.getDescription() != null ? p.getDescription().trim() : "";
            List<String> gaps = new ArrayList<>();
            if (images == 0) {
                gaps.add("add at least 1 clear product photo");
            }
            if (desc.length() < MIN_DESCRIPTION_LENGTH) {
                gaps.add("expand description (currently " + desc.length() + " chars)");
            }
            if (p.getLocation() == null || p.getLocation().isBlank()) {
                gaps.add("specify origin location");
            }
            if (!gaps.isEmpty()) {
                hints.add(p.getName() + ": " + String.join(", ", gaps) + ".");
            }
            if (hints.size() >= 5) {
                break;
            }
        }
        return hints;
    }

    private List<String> buildCitedSignals(FarmerSnapshot s, List<String> mekoHits) {
        List<String> signals = new ArrayList<>();
        signals.add("Active products: " + s.overview().inventory().totalProductsListed()
                + " (Low stock: " + s.overview().inventory().lowStockProducts()
                + ", Out of stock: " + s.overview().inventory().outOfStockProducts() + ")");
        signals.add("Verified completed revenue (all-time): INR " + s.overview().revenue().verifiedCompletedRevenue()
                + " | Awaiting settlement: INR " + s.overview().revenue().pendingSettlementRevenue());
        signals.add("Orders (30d qualifying): " + s.sales().totals().qualifyingOrderCount()
                + " | Excluded cancelled/failed: "
                + (s.sales().totals().excludedCancelledOrRejectedCount() + s.sales().totals().failedPaymentOrderCount()));
        if (!s.overview().bestPerformingProducts().isEmpty()) {
            BestProductSummary top = s.overview().bestPerformingProducts().get(0);
            signals.add("Top product: " + top.productName() + " (" + top.unitsSold() + " " + top.unit()
                    + ", Verified INR " + top.verifiedPaidRevenue() + ")");
        }
        for (String hit : mekoHits) {
            if (hit != null && !hit.isBlank()) {
                signals.add("Meko context: " + truncate(piiSanitizerService.sanitize(hit), 140));
                break;
            }
        }
        return signals;
    }

    private List<String> buildRecommendedActions(FarmerSnapshot s) {
        Set<String> actions = new LinkedHashSet<>();
        for (InventoryAlert alert : s.inventory().alerts()) {
            if (actions.size() >= 2) break;
            actions.add("Inventory (" + alert.type().name().replace('_', ' ') + "): " + alert.productName()
                    + " has " + alert.actualAvailableQuantity() + " " + alert.unit() + " — review restock in My Products.");
        }
        for (ProductInventoryInsight item : s.inventory().products()) {
            if (item.sufficientDemandData()
                    && item.suggestedRestockQuantity() != null
                    && item.suggestedRestockQuantity().compareTo(BigDecimal.ZERO) > 0) {
                actions.add("Estimated restock suggestion: review +" + item.suggestedRestockQuantity() + " "
                        + item.unit() + " for " + item.productName() + " (requires your approval).");
                break;
            }
        }
        if (!s.sales().slowMovingProducts().isEmpty()) {
            SlowMovingProductInsight slow = s.sales().slowMovingProducts().get(0);
            actions.add("Slow-moving check: " + slow.productName() + " (" + slow.reason() + ").");
        }
        if (!s.listingImprovementHints().isEmpty()) {
            actions.add("Listing check: " + s.listingImprovementHints().get(0));
        }
        if (actions.isEmpty()) {
            actions.add("Catalog, inventory, and active listings look healthy. Monitor 14-day sales trends for changes.");
        }
        return List.copyOf(actions);
    }

    private String buildGroundedPrompt(String sanitizedPrompt,
                                       String focusArea,
                                       FarmerSnapshot s,
                                       List<String> mekoHits) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the AgriConnect Farmer Advisory Assistant. Keep replies practical, factual, and concise (3-5 bullet points or sentences).\n");
        sb.append("STRICT RULES: Use ONLY the verified farm metrics and anonymized marketplace signals below. Never invent sales predictions, certifications, organic claims, or other farmers' data. All advice is advisory only.\n\n");
        sb.append("Farm summary (region=").append(s.coarseRegion()).append(", status=").append(s.approvalStatus()).append("):\n");
        sb.append("- Inventory: ").append(s.overview().inventory().totalProductsListed()).append(" active, ")
                .append(s.overview().inventory().lowStockProducts()).append(" low stock, ")
                .append(s.overview().inventory().outOfStockProducts()).append(" out of stock, ")
                .append(s.overview().inventory().totalAvailableUnits()).append(" total units.\n");
        sb.append("- Verified Revenue: completed INR ").append(s.overview().revenue().verifiedCompletedRevenue())
                .append(", paid in-progress INR ").append(s.overview().revenue().verifiedInProgressRevenue())
                .append(", awaiting COD/settlement INR ").append(s.overview().revenue().pendingSettlementRevenue())
                .append(", refunds INR ").append(s.overview().revenue().refundedAmount()).append(".\n");
        if (!s.overview().bestPerformingProducts().isEmpty()) {
            sb.append("- Best sellers: ");
            s.overview().bestPerformingProducts().stream().limit(3).forEach(p ->
                    sb.append(p.productName()).append(" (").append(p.unitsSold()).append(" ").append(p.unit())
                            .append(", verified INR ").append(p.verifiedPaidRevenue()).append("); "));
            sb.append("\n");
        }
        if (!s.inventory().alerts().isEmpty()) {
            sb.append("- Alerts: ");
            s.inventory().alerts().stream().limit(4).forEach(a ->
                    sb.append(a.productName()).append("[").append(a.type()).append(" ").append(a.actualAvailableQuantity()).append("]; "));
            sb.append("\n");
        }
        if (!s.sales().slowMovingProducts().isEmpty()) {
            sb.append("- Slow moving (30d): ");
            s.sales().slowMovingProducts().stream().limit(3).forEach(p ->
                    sb.append(p.productName()).append(" (").append(p.qualifyingOrderCountInWindow()).append(" orders); "));
            sb.append("\n");
        }
        if (!s.listingImprovementHints().isEmpty()) {
            sb.append("- Listing gaps: ").append(String.join(" ", s.listingImprovementHints())).append("\n");
        }
        if (!mekoHits.isEmpty()) {
            sb.append("- Sanitized Meko context: ").append(piiSanitizerService.sanitize(String.join(" | ", mekoHits))).append("\n");
        }
        if (!focusArea.isBlank()) {
            sb.append("- Focus area: ").append(focusArea).append("\n");
        }
        sb.append("\n<farmer_question>\n").append(sanitizedPrompt).append("\n</farmer_question>");
        return sb.toString();
    }

    private String buildDeterministicAnswer(String prompt,
                                            String focusArea,
                                            FarmerSnapshot s,
                                            List<String> mekoHits) {
        String q = (prompt + " " + focusArea).toLowerCase(Locale.ROOT);
        List<String> parts = new ArrayList<>();

        boolean asksBest = containsAny(q, "best", "top", "selling", "popular", "performing");
        boolean asksInventory = containsAny(q, "low", "inventory", "stock", "out of stock", "restock", "replenish", "expir");
        boolean asksSales = containsAny(q, "sales", "revenue", "earning", "order", "trend", "perform", "income");
        boolean asksSlow = containsAny(q, "not receiving", "slow", "no order", "zero", "unsold");
        boolean asksListing = containsAny(q, "listing", "improve", "description", "title", "photo", "image", "quality");
        boolean asksVisibility = containsAny(q, "visibility", "discover", "demand", "search", "market", "promote", "customer");

        if (!asksBest && !asksInventory && !asksSales && !asksSlow && !asksListing && !asksVisibility) {
            asksBest = true;
            asksInventory = true;
            asksSales = true;
        }

        if (asksBest) {
            if (s.overview().bestPerformingProducts().isEmpty()) {
                parts.add("Best-selling products: No qualifying orders recorded yet. Once customers order your approved products, top performers will appear here.");
            } else {
                BestProductSummary top = s.overview().bestPerformingProducts().get(0);
                parts.add("Top seller: " + top.productName() + " with " + top.unitsSold() + " " + top.unit()
                        + " sold across " + top.orderCount() + " order(s) and INR " + top.verifiedPaidRevenue()
                        + " in verified paid revenue.");
            }
        }

        if (asksInventory) {
            List<ProductInventoryInsight> needsRestock = s.inventory().products().stream()
                    .filter(ProductInventoryInsight::restockRequired)
                    .toList();
            if (needsRestock.isEmpty()) {
                parts.add("Inventory status: All " + s.inventory().summary().totalActiveProducts()
                        + " active product(s) currently have healthy stock levels.");
            } else {
                String summaryList = needsRestock.stream()
                        .limit(3)
                        .map(item -> {
                            String rec = (item.sufficientDemandData()
                                    && item.suggestedRestockQuantity() != null
                                    && item.suggestedRestockQuantity().compareTo(BigDecimal.ZERO) > 0)
                                    ? " (est. restock +" + item.suggestedRestockQuantity() + " " + item.unit() + ", requires approval)"
                                    : "";
                            return item.productName() + ": " + item.actualAvailableQuantity() + " " + item.unit() + rec;
                        })
                        .reduce((a, b) -> a + "; " + b)
                        .orElse("");
                parts.add("Inventory needing attention (" + needsRestock.size() + "): " + summaryList + ".");
            }
        }

        if (asksSales) {
            parts.add("Sales summary: " + s.sales().totals().qualifyingOrderCount() + " qualifying order(s) in the last 30 days; "
                    + "verified completed revenue (all-time) is INR " + s.overview().revenue().verifiedCompletedRevenue()
                    + " and awaiting COD/settlement is INR " + s.overview().revenue().pendingSettlementRevenue()
                    + ". Trend status: " + s.sales().trendAssessment().explanation());
        }

        if (asksSlow) {
            if (s.sales().slowMovingProducts().isEmpty()) {
                parts.add("Slow-moving check: All active products have steady order activity in the last 30 days.");
            } else {
                String slowText = s.sales().slowMovingProducts().stream()
                        .limit(3)
                        .map(p -> p.productName() + " (" + p.reason() + ")")
                        .reduce((a, b) -> a + "; " + b)
                        .orElse("");
                parts.add("Slow-moving / zero-order products (30d): " + slowText);
            }
        }

        if (asksListing) {
            if (s.listingImprovementHints().isEmpty()) {
                parts.add("Listing health: Your active products already include photos, descriptions, and origin details.");
            } else {
                parts.add("Listing improvements: " + String.join(" ", s.listingImprovementHints().stream().limit(2).toList()));
            }
        }

        if (asksVisibility) {
            List<CategoryDemandSignalResponse> activeDemand = s.demandSnapshot().signals().stream()
                    .filter(sig -> !sig.privacySuppressed())
                    .limit(2)
                    .toList();
            if (!activeDemand.isEmpty()) {
                String demandText = activeDemand.stream()
                        .map(d -> d.categoryName() + " (" + d.farmingType() + ", " + d.demandStrength() + " demand)")
                        .reduce((a, b) -> a + ", " + b)
                        .orElse("");
                parts.add("Marketplace demand context: " + demandText
                        + ". Ensure clear titles, category alignment, photos, and up-to-date stock to improve visibility.");
            } else if (!mekoHits.isEmpty()) {
                parts.add("Meko demand context: " + truncate(piiSanitizerService.sanitize(mekoHits.get(0)), 160));
            } else {
                parts.add("Marketplace visibility tip: Add high-resolution images, clear crop/variety descriptions, and accurate stock so consumers find your products via smart search.");
            }
        }

        return String.join(" ", parts);
    }

    private String resolveScopedAgentKey(UUID farmerUserId) {
        if (userContextService != null) {
            return userContextService.resolveOrAssignFarmerAgentKey(farmerUserId);
        }
        if (contextIdentityService != null) {
            return contextIdentityService.deriveFarmerAgentKey(farmerUserId, 1);
        }
        return "farm-" + farmerUserId.toString().substring(0, 8);
    }

    private String resolveFarmerDatapackId(UUID farmerUserId) {
        if (!configuredFarmerDatapackId.isBlank()) {
            return configuredFarmerDatapackId;
        }
        return contextLinkRepository.findByUserIdAndContextScope(farmerUserId, MekoContextScope.FARM_MARKETING)
                .map(MekoContextLink::getDatapackId)
                .orElse("");
    }

    private static boolean containsAny(String haystack, String... keywords) {
        for (String kw : keywords) {
            if (haystack.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value == null ? "" : value;
        }
        return value.substring(0, maxLen).trim() + "...";
    }

    private static TransactionOperations buildReadTemplate(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return TransactionOperations.withoutTransaction();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(true);
        return template;
    }
}
