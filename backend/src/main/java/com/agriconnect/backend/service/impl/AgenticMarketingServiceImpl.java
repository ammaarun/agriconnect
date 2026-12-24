package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CreateCampaignRequest;
import com.agriconnect.backend.dto.MarketingCampaignResponse;
import com.agriconnect.backend.dto.MekoStatusResponse;
import com.agriconnect.backend.dto.RecordCampaignOutcomeRequest;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MarketingCampaign;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.CampaignStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MarketingCampaignRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.service.AgenticMarketingService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AgenticMarketingServiceImpl implements AgenticMarketingService {

    private static final Logger log = LoggerFactory.getLogger(AgenticMarketingServiceImpl.class);
    private static final String RESEARCH_AGENT_ID = "agriconnect-research-agent";
    private static final String COPY_AGENT_ID = "agriconnect-copy-agent";
    private static final String TRACE_AGENT_ID = "agriconnect-trace-agent";

    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductRepository productRepository;
    private final MarketingCampaignRepository campaignRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final MekoGateway mekoGateway;
    private final GeminiAdvisoryClient geminiClient;
    private final PiiSanitizerService piiSanitizerService;
    private final DemandAggregationService demandAggregationService;
    private final String configuredFarmerDatapackId;

    public AgenticMarketingServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            MarketingCampaignRepository campaignRepository,
            MekoContextLinkRepository contextLinkRepository,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            DemandAggregationService demandAggregationService,
            @Value("${app.meko.farmer-datapack-id:}") String configuredFarmerDatapackId) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.productRepository = productRepository;
        this.campaignRepository = campaignRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.mekoGateway = mekoGateway;
        this.geminiClient = geminiClient;
        this.piiSanitizerService = piiSanitizerService;
        this.demandAggregationService = demandAggregationService;
        this.configuredFarmerDatapackId = configuredFarmerDatapackId != null
                ? configuredFarmerDatapackId.trim() : "";
    }

    @Override
    public MekoStatusResponse getMekoStatus() {
        MekoGateway.MekoConnectionStatus status = mekoGateway.checkConnection();
        return new MekoStatusResponse(
                status.configured(),
                status.connected(),
                status.mcpUrl(),
                status.datapackCount(),
                status.toolCount(),
                status.message());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MarketingCampaignResponse> listCampaigns(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        return campaignRepository.findByFarmerIdOrderByCycleNumberDesc(farmer.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public MarketingCampaignResponse generateCampaign(UUID farmerUserId, CreateCampaignRequest request) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));

        Product targetProduct = resolveTargetProduct(farmer, request.targetProductId());
        Optional<MekoContextLink> linkOpt = resolveFarmerContextLink(farmer);
        String datapackId = linkOpt.map(MekoContextLink::getDatapackId).orElse("");
        String sanitizedObjective = piiSanitizerService.sanitize(request.objective());

        int cycleNumber = campaignRepository.countByFarmerId(farmer.getId()) + 1;

        // 1. Research & Segmentation Agent: query Meko context_search (KB + memory) with resilient fallback
        List<String> recalledTexts = new ArrayList<>();
        int kbHitsCount = 0;
        if (!datapackId.isBlank()) {
            try {
                MekoGateway.MekoContextSearchResult ctxResult = mekoGateway.contextSearch(
                        datapackId,
                        RESEARCH_AGENT_ID,
                        "campaign cycle outcome discount audience consumer demand " + sanitizedObjective,
                        "auto",
                        5);
                kbHitsCount = ctxResult.knowledgeBaseHits().size();
                recalledTexts.addAll(ctxResult.allTexts());
                if (recalledTexts.isEmpty()) {
                    mekoGateway.searchMemories(
                                    datapackId,
                                    RESEARCH_AGENT_ID,
                                    "campaign cycle outcome discount audience " + sanitizedObjective)
                            .stream()
                            .map(MekoGateway.MekoMemoryHit::text)
                            .limit(3)
                            .forEach(recalledTexts::add);
                }
            } catch (Exception ex) {
                log.warn("Meko research fallback to PostgreSQL demand signals: {}", ex.getMessage());
            }
        }

        DemandAggregationService.DemandSnapshot demandSnapshot = demandAggregationService.buildAnonymizedDemandSnapshot();
        if (recalledTexts.isEmpty() && !demandSnapshot.signals().isEmpty()) {
            var top = demandSnapshot.signals().getFirst();
            recalledTexts.add(String.format("Aggregated Demand Bridge: %s (%s) has %s demand (%d orders, %d wishlist)",
                    top.categoryName(), top.farmingType(), top.demandStrength(), top.orderCount(), top.wishlistCount()));
        }

        String learningsUsed = recalledTexts.isEmpty()
                ? "Initial Cycle: no prior campaign learnings in Meko datapack yet."
                : recalledTexts.stream().limit(3).collect(Collectors.joining(" | "));

        String targetSegment = chooseSegment(targetProduct, request, learningsUsed);
        BigDecimal recommendedDiscount = chooseDiscount(cycleNumber, learningsUsed, targetProduct);

        // 2. Copy & Offer Agent: produce grounded agricultural campaign copy (with optional Gemini enhancement)
        String campaignTitle = buildCampaignTitle(farmer, targetProduct, cycleNumber);
        String promoMessage = buildCampaignCopy(farmer, targetProduct, sanitizedObjective, targetSegment,
                recommendedDiscount, learningsUsed, cycleNumber);

        String effectiveDatapackLabel = datapackId.isBlank() ? "local-postgres-fallback" : datapackId;
        String decisionTrace = buildDecisionTrace(
                farmer, targetProduct, cycleNumber, targetSegment, recommendedDiscount,
                recalledTexts.size(), kbHitsCount, effectiveDatapackLabel);

        // 3. Trace & Learning Agent: persist rationale and generated strategy back into Meko (PII-sanitized)
        String memoryPlan = piiSanitizerService.sanitize(String.format(
                "Cycle %d generated for %s (%s): segment='%s', discount=%s%%, objective='%s'.",
                cycleNumber,
                farmer.getFarmName(),
                targetProduct != null ? targetProduct.getName() : "Full Farm Catalog",
                targetSegment,
                recommendedDiscount,
                sanitizedObjective));

        if (!datapackId.isBlank()) {
            try {
                mekoGateway.addMemory(
                        datapackId,
                        COPY_AGENT_ID,
                        memoryPlan,
                        Map.of("cycle", cycleNumber, "type", "campaign_plan"));

                mekoGateway.recordTrace(
                        datapackId,
                        TRACE_AGENT_ID,
                        "Campaign-Cycle-" + cycleNumber,
                        "Objective: " + sanitizedObjective + " | Meko context: " + piiSanitizerService.sanitize(learningsUsed),
                        "Segment=" + targetSegment + ", Discount=" + recommendedDiscount + "%, Copy=" + campaignTitle);
            } catch (Exception ex) {
                log.warn("Meko trace/memory persistence fallback skipped: {}", ex.getMessage());
            }
        }

        MarketingCampaign campaign = new MarketingCampaign();
        campaign.setFarmer(farmer);
        campaign.setTargetProduct(targetProduct);
        campaign.setMekoDatapackId(effectiveDatapackLabel);
        campaign.setCycleNumber(cycleNumber);
        campaign.setObjective(sanitizedObjective);
        campaign.setTargetSegment(targetSegment);
        campaign.setCampaignTitle(campaignTitle);
        campaign.setPromoMessage(promoMessage);
        campaign.setRecommendedDiscountPct(recommendedDiscount);
        campaign.setMekoLearningsUsed(learningsUsed);
        campaign.setDecisionTrace(decisionTrace);
        campaign.setStatus(CampaignStatus.GENERATED);

        return toResponse(campaignRepository.saveAndFlush(campaign));
    }

    @Override
    @Transactional
    public MarketingCampaignResponse recordOutcome(UUID farmerUserId,
                                                   UUID campaignId,
                                                   RecordCampaignOutcomeRequest request) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));

        MarketingCampaign campaign = campaignRepository.findWithDetailsById(campaignId)
                .orElseThrow(() -> new ResourceNotFoundException("Campaign not found"));

        if (!campaign.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You can only record outcomes for your own campaigns");
        }

        String sanitizedNotes = piiSanitizerService.sanitize(request.outcomeNotes());
        campaign.setConversionsCount(request.conversionsCount());
        campaign.setRevenueImpact(request.revenueImpact());
        campaign.setOutcomeNotes(sanitizedNotes);
        campaign.setStatus(CampaignStatus.COMPLETED);

        String learningText = piiSanitizerService.sanitize(String.format(
                "Cycle %d Outcome Learning (%s, segment=%s, discount=%s%%): %d conversions, INR %s revenue. Key takeaway: %s",
                campaign.getCycleNumber(),
                campaign.getTargetProduct() != null ? campaign.getTargetProduct().getName() : farmer.getFarmName(),
                campaign.getTargetSegment(),
                campaign.getRecommendedDiscountPct(),
                request.conversionsCount(),
                request.revenueImpact(),
                sanitizedNotes));

        String dpId = campaign.getMekoDatapackId();
        if (dpId != null && !dpId.isBlank() && !"local-postgres-fallback".equals(dpId)) {
            try {
                mekoGateway.addMemory(
                        dpId,
                        TRACE_AGENT_ID,
                        learningText,
                        Map.of("cycle", campaign.getCycleNumber(), "kind", "campaign_outcome"));

                mekoGateway.recordTrace(
                        dpId,
                        TRACE_AGENT_ID,
                        "Campaign-Outcome-Cycle-" + campaign.getCycleNumber(),
                        "Recorded campaign outcome metrics",
                        learningText);
            } catch (Exception ex) {
                log.warn("Meko outcome persistence fallback skipped: {}", ex.getMessage());
            }
        }

        return toResponse(campaignRepository.saveAndFlush(campaign));
    }

    private Product resolveTargetProduct(FarmerProfile farmer, UUID targetProductId) {
        if (targetProductId == null) {
            return productRepository.findAll(
                            ProductSpecifications.filter(farmer.getId(), ApprovalStatus.APPROVED, true),
                            PageRequest.of(0, 1))
                    .stream()
                    .findFirst()
                    .orElse(null);
        }
        Product product = productRepository.findWithDetailsById(targetProductId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!product.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You can only target your own farm products");
        }
        return product;
    }

    private Optional<MekoContextLink> resolveFarmerContextLink(FarmerProfile farmer) {
        Optional<MekoContextLink> existing = contextLinkRepository.findByUserIdAndContextScope(
                farmer.getUser().getId(), MekoContextScope.FARM_MARKETING);
        if (!configuredFarmerDatapackId.isBlank()) {
            if (existing.isPresent()) {
                MekoContextLink link = existing.get();
                if (!configuredFarmerDatapackId.equals(link.getDatapackId())) {
                    link.setDatapackId(configuredFarmerDatapackId);
                    link.setDatapackName(configuredDatapackLabel("agriconnect-farm", configuredFarmerDatapackId));
                    return Optional.of(contextLinkRepository.saveAndFlush(link));
                }
                return existing;
            }
            MekoContextLink link = new MekoContextLink();
            link.setUser(farmer.getUser());
            link.setContextScope(MekoContextScope.FARM_MARKETING);
            link.setDatapackId(configuredFarmerDatapackId);
            link.setDatapackName(configuredDatapackLabel("agriconnect-farm", configuredFarmerDatapackId));
            return Optional.of(contextLinkRepository.saveAndFlush(link));
        }
        if (existing.isPresent()) {
            return existing;
        }
        try {
            if (!mekoGateway.isConfigured()) {
                return Optional.empty();
            }
            String shortId = farmer.getId().toString().substring(0, 8);
            MekoGateway.MekoDatapackInfo info = mekoGateway.ensureDatapack("agriconnect-farm-" + shortId);
            if (info == null || info.id() == null || info.id().isBlank()) {
                return Optional.empty();
            }

            MekoContextLink link = new MekoContextLink();
            link.setUser(farmer.getUser());
            link.setContextScope(MekoContextScope.FARM_MARKETING);
            link.setDatapackId(info.id());
            link.setDatapackName(info.name() != null ? info.name() : "agriconnect-farm");
            return Optional.of(contextLinkRepository.saveAndFlush(link));
        } catch (Exception ex) {
            log.warn("Meko farmer datapack lookup fallback: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private String configuredDatapackLabel(String prefix, String datapackId) {
        return datapackId.length() >= 8 ? prefix + "-" + datapackId.substring(0, 8) : prefix + "-configured";
    }

    private String chooseSegment(Product product, CreateCampaignRequest request, String learnings) {
        String lowerLearnings = learnings.toLowerCase(Locale.ROOT);
        if (request.audienceHint() != null && !request.audienceHint().isBlank()) {
            return piiSanitizerService.sanitize(request.audienceHint());
        }
        if (lowerLearnings.contains("repeat") || lowerLearnings.contains("subscription")) {
            return "Repeat Farm-Fresh Subscribers & Loyal Households";
        }
        if (lowerLearnings.contains("bundle") || lowerLearnings.contains("family")) {
            return "Weekly Family Basket & Value-Pack Buyers";
        }
        if (product != null && product.getFarmingType() == FarmingType.ORGANIC) {
            return "Certified Organic & Clean-Eating Urban Households";
        }
        return "Local Farm-to-Doorstep Fresh Produce Shoppers";
    }

    private BigDecimal chooseDiscount(int cycleNumber, String learnings, Product product) {
        String lower = learnings.toLowerCase(Locale.ROOT);
        if (lower.contains("price") || lower.contains("discount") || lower.contains("low conversion")) {
            return new BigDecimal("12.00");
        }
        if (lower.contains("margin") || lower.contains("no discount") || lower.contains("sold out")) {
            return new BigDecimal("5.00");
        }
        if (product != null && product.getAvailableQuantity().compareTo(new BigDecimal("25")) >= 0) {
            return cycleNumber > 1 ? new BigDecimal("10.00") : new BigDecimal("8.00");
        }
        return new BigDecimal("5.00");
    }

    private String buildCampaignTitle(FarmerProfile farmer, Product product, int cycleNumber) {
        String itemLabel = product != null ? product.getName() : "Fresh Farm Harvest";
        return String.format("%s — %s Direct Harvest (Cycle %d)", farmer.getFarmName(), itemLabel, cycleNumber);
    }

    private String buildCampaignCopy(FarmerProfile farmer,
                                     Product product,
                                     String objective,
                                     String segment,
                                     BigDecimal discountPct,
                                     String learningsUsed,
                                     int cycleNumber) {
        String productSummary = product != null
                ? String.format("%s (INR %s / %s, %s)",
                        product.getName(), product.getPrice(), product.getUnit(), product.getFarmingType())
                : "Fresh seasonal produce from " + farmer.getFarmName();

        String aiPrompt = String.format(
                "Write a concise 2-3 sentence agricultural marketplace promotional message for '%s' in %s, %s.\n"
                        + "Product: %s\nObjective: %s\nTarget segment: %s\nSuggested offer: %s%% off\n"
                        + "Cycle #%d learnings & demand bridge from Meko: %s\nKeep it warm, trustworthy, and specific.",
                farmer.getFarmName(), farmer.getCity(), farmer.getState(),
                productSummary, objective, segment, discountPct, cycleNumber, learningsUsed);

        return geminiClient.generateText(aiPrompt).orElseGet(() -> String.format(
                "Fresh from %s (%s, %s): Enjoy %s with %s%% direct-from-farm savings! "
                        + "Tailored for %s based on %s — order today on AgriConnect for farm-to-doorstep freshness.",
                farmer.getFarmName(),
                farmer.getCity(),
                farmer.getState(),
                productSummary,
                discountPct,
                segment,
                cycleNumber > 1 ? "Meko Cycle learnings & demand context" : "current seasonal harvest demand"));
    }

    private String buildDecisionTrace(FarmerProfile farmer,
                                      Product product,
                                      int cycleNumber,
                                      String segment,
                                      BigDecimal discountPct,
                                      int recalledCount,
                                      int kbHitsCount,
                                      String datapackId) {
        return String.format(
                "1) ResearchAgent queried Meko datapack %s (%d context hits, %d KB passages). "
                        + "2) CopyAgent targeted '%s' for %s (%s) with %s%% offer (Gemini active: %s). "
                        + "3) TraceAgent persisted PII-sanitized Cycle %d rationale and learnings to Meko.",
                datapackId,
                recalledCount,
                kbHitsCount,
                segment,
                product != null ? product.getName() : farmer.getFarmName(),
                farmer.getCity(),
                discountPct,
                geminiClient.isConfigured(),
                cycleNumber);
    }

    private MarketingCampaignResponse toResponse(MarketingCampaign c) {
        return new MarketingCampaignResponse(
                c.getId(),
                c.getTargetProduct() != null ? c.getTargetProduct().getId() : null,
                c.getTargetProduct() != null ? c.getTargetProduct().getName() : null,
                c.getMekoDatapackId(),
                c.getCycleNumber(),
                c.getObjective(),
                c.getTargetSegment(),
                c.getCampaignTitle(),
                c.getPromoMessage(),
                c.getRecommendedDiscountPct(),
                c.getMekoLearningsUsed(),
                c.getDecisionTrace(),
                c.getStatus(),
                c.getConversionsCount(),
                c.getRevenueImpact(),
                c.getOutcomeNotes(),
                c.getCreatedAt());
    }
}
