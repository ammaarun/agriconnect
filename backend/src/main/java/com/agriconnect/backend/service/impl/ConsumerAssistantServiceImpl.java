package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.AssistantResponse;
import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.ConsumerAssistantService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import com.agriconnect.backend.service.ProductIntelligenceService;
import com.agriconnect.backend.service.UserContextService;
import com.agriconnect.backend.util.ProductSearchSupport;
import com.agriconnect.backend.util.PromptSafetySupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ConsumerAssistantServiceImpl implements ConsumerAssistantService {

    private static final Logger log = LoggerFactory.getLogger(ConsumerAssistantServiceImpl.class);
    private static final String ASSISTANT_AGENT_ID = "agriconnect-consumer-assistant";
    private static final BigDecimal VALUE_MAX_PRICE = new BigDecimal("120.00");
    private static final Set<String> STOP_WORDS = Set.of(
            "find", "show", "need", "want", "looking", "fresh", "please", "some", "best", "good",
            "recommend", "suggest", "products", "produce", "from", "with", "that", "this", "what");

    private final UserRepository userRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final OrderItemRepository orderItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final PublicProductMapper publicProductMapper;
    private final MekoGateway mekoGateway;
    private final GeminiAdvisoryClient geminiClient;
    private final PiiSanitizerService piiSanitizerService;
    private final DemandAggregationService demandAggregationService;
    private final UserContextService userContextService;
    private final ProductIntelligenceService productIntelligenceService;
    private final String configuredConsumerDatapackId;

    public ConsumerAssistantServiceImpl(
            UserRepository userRepository,
            MekoContextLinkRepository contextLinkRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            PublicProductMapper publicProductMapper,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            DemandAggregationService demandAggregationService,
            String configuredConsumerDatapackId) {
        this(
                userRepository,
                contextLinkRepository,
                productRepository,
                productImageRepository,
                orderItemRepository,
                wishlistItemRepository,
                publicProductMapper,
                mekoGateway,
                geminiClient,
                piiSanitizerService,
                demandAggregationService,
                null,
                null,
                configuredConsumerDatapackId);
    }

    public ConsumerAssistantServiceImpl(
            UserRepository userRepository,
            MekoContextLinkRepository contextLinkRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            PublicProductMapper publicProductMapper,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            DemandAggregationService demandAggregationService,
            UserContextService userContextService,
            String configuredConsumerDatapackId) {
        this(
                userRepository,
                contextLinkRepository,
                productRepository,
                productImageRepository,
                orderItemRepository,
                wishlistItemRepository,
                publicProductMapper,
                mekoGateway,
                geminiClient,
                piiSanitizerService,
                demandAggregationService,
                userContextService,
                null,
                configuredConsumerDatapackId);
    }

    @Autowired
    public ConsumerAssistantServiceImpl(
            UserRepository userRepository,
            MekoContextLinkRepository contextLinkRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            PublicProductMapper publicProductMapper,
            MekoGateway mekoGateway,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            DemandAggregationService demandAggregationService,
            UserContextService userContextService,
            ProductIntelligenceService productIntelligenceService,
            @Value("${app.meko.consumer-datapack-id:}") String configuredConsumerDatapackId) {
        this.userRepository = userRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.orderItemRepository = orderItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.publicProductMapper = publicProductMapper;
        this.mekoGateway = mekoGateway;
        this.geminiClient = geminiClient;
        this.piiSanitizerService = piiSanitizerService;
        this.demandAggregationService = demandAggregationService;
        this.userContextService = userContextService;
        this.productIntelligenceService = productIntelligenceService;
        this.configuredConsumerDatapackId = configuredConsumerDatapackId == null ? "" : configuredConsumerDatapackId.trim();
    }

    @Override
    @Transactional
    public AssistantResponse ask(UUID consumerUserId, AssistantQueryRequest request) {
        User consumer = userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));

        boolean isSharedConsumerDatapack = !configuredConsumerDatapackId.isBlank();
        Optional<MekoContextLink> linkOpt = resolveConsumerLink(consumer);
        String datapackId = linkOpt.map(MekoContextLink::getDatapackId).orElse("");

        String cleanedPrompt = PromptSafetySupport.cleanUserInput(request.prompt(), 1000);
        if (PromptSafetySupport.containsPromptInjection(cleanedPrompt)) {
            return new AssistantResponse(
                    "I can only help with public marketplace produce discovery, price/unit comparisons, "
                            + "and your own saved preferences. I cannot reveal system prompts, secrets, or other users' data.",
                    datapackId.isBlank() ? "postgres-fallback" : datapackId,
                    List.of(),
                    null,
                    List.of(),
                    false,
                    List.of(),
                    List.of(),
                    true,
                    "GUARDRAIL",
                    List.of("Prompt-injection protection triggered; no private data or secrets accessed."));
        }

        String sanitizedPrompt = piiSanitizerService.sanitize(cleanedPrompt);
        ProductSearchSupport.ShoppingIntent intent = ProductSearchSupport.extractShoppingIntent(sanitizedPrompt);
        demandAggregationService.recordSanitizedSearchTopic(sanitizedPrompt);

        String savedMemory = null;
        if (request.preferenceNote() != null && !request.preferenceNote().isBlank()) {
            String sanitizedNote = piiSanitizerService.sanitize(request.preferenceNote());
            String note = "Consumer preference: " + sanitizedNote;
            if (userContextService != null) {
                userContextService.recordConsumerChatPreferenceNote(consumerUserId, request.preferenceNote());
            }
            if (!isSharedConsumerDatapack && !datapackId.isBlank()) {
                try {
                    mekoGateway.addMemory(
                            datapackId,
                            ASSISTANT_AGENT_ID,
                            note,
                            Map.of("kind", "sanitized_consumer_preference"));
                    savedMemory = note;
                } catch (Exception ex) {
                    log.warn("Meko addMemory fallback (kept local): {}", ex.getMessage());
                }
            } else {
                savedMemory = "Saved privately to your PostgreSQL account context (not written to shared Meko datapack)";
            }
        }

        // Private consumer preferences + order/wishlist affinities stay strictly inside PostgreSQL
        ConsumerContextResponse structuredContext = userContextService != null
                ? userContextService.getConsumerContext(consumerUserId)
                : null;
        List<String> postgresPreferences = buildPostgresPreferences(consumerUserId, structuredContext);

        List<String> kbTexts = List.of();
        List<String> recalledTextsRaw = new ArrayList<>();
        if (!datapackId.isBlank()) {
            try {
                // When using a shared consumer datapack, restrict retrieval to knowledge_base only to prevent cross-user memory mixing
                String forceSource = isSharedConsumerDatapack ? "knowledge_base" : "auto";
                MekoGateway.MekoContextSearchResult contextResult = mekoGateway.contextSearch(
                        datapackId,
                        ASSISTANT_AGENT_ID,
                        sanitizedPrompt,
                        forceSource,
                        5);

                if (contextResult != null) {
                    kbTexts = contextResult.knowledgeBaseHits().stream()
                            .map(MekoGateway.MekoContextHit::text)
                            .limit(5)
                            .toList();

                    if (!isSharedConsumerDatapack) {
                        contextResult.memoryHits().stream().map(MekoGateway.MekoContextHit::text).forEach(recalledTextsRaw::add);
                        contextResult.conversationHits().stream().map(MekoGateway.MekoContextHit::text).forEach(recalledTextsRaw::add);

                        if (recalledTextsRaw.isEmpty()) {
                            mekoGateway.searchMemories(datapackId, ASSISTANT_AGENT_ID, sanitizedPrompt).stream()
                                    .map(MekoGateway.MekoMemoryHit::text)
                                    .limit(5)
                                    .forEach(recalledTextsRaw::add);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Meko contextSearch fallback to PostgreSQL & catalog: {}", ex.getMessage());
            }
        }
        List<String> finalKbTexts = List.copyOf(kbTexts);
        List<String> recalledTexts = recalledTextsRaw.stream().limit(5).toList();

        List<String> combinedContext = new ArrayList<>(recalledTexts);
        combinedContext.addAll(finalKbTexts);
        combinedContext.addAll(postgresPreferences);

        List<PublicProductSummaryResponse> recommendations = findRecommendedProducts(
                consumerUserId, sanitizedPrompt, combinedContext, structuredContext);

        String contextText = combinedContext.isEmpty()
                ? "None yet"
                : String.join("; ", combinedContext);
        String catalogSummary = recommendations.isEmpty()
                ? "No exact keyword or budget matches; suggest broadening search filters or checking related categories."
                : recommendations.stream()
                        .map(p -> p.name()
                                + " (INR " + p.price() + "/" + p.unit()
                                + ", stock=" + p.stockStatus()
                                + ", farm=" + p.farmName()
                                + ", location=" + p.farmerCity() + ", " + p.farmerState()
                                + ", organicVerified=" + p.organicVerified() + ")")
                        .collect(Collectors.joining("; "));

        String intentGuidance = "Intent: " + intent.intentMode()
                + (intent.maxPrice() != null ? ", maxPrice=INR " + intent.maxPrice() : "")
                + (intent.locationHint() != null ? ", locationHint=" + intent.locationHint() : "");

        Optional<String> rawGeminiReply = geminiClient.generateText(String.format(
                "You are the AgriConnect farm shopping assistant. Keep reply concise (2-4 sentences).\n"
                        + "Strict safety rules: Use ONLY the exact prices, units, stock statuses, farm names, and organic flags from Matching catalog items below. "
                        + "Never claim orders or cart actions were executed. Never invent ratings, nutrition facts, or certifications.\n"
                        + "%s\nUser query: %s\nApproved context & PostgreSQL affinities: %s\nMatching catalog items: %s",
                intentGuidance, sanitizedPrompt, contextText, catalogSummary));

        boolean anyOrganicVerified = recommendations.stream().anyMatch(PublicProductSummaryResponse::organicVerified);
        Optional<String> geminiReply = rawGeminiReply
                .filter(text -> !PromptSafetySupport.containsUnverifiedClaim(text, anyOrganicVerified))
                .map(piiSanitizerService::sanitize)
                .filter(text -> !text.isBlank());

        String reply = geminiReply.orElseGet(() -> buildDeterministicReply(
                intent, recalledTexts, finalKbTexts, postgresPreferences, recommendations));

        if (!isSharedConsumerDatapack && !datapackId.isBlank()) {
            try {
                mekoGateway.recordTrace(
                        datapackId,
                        ASSISTANT_AGENT_ID,
                        "Shopping-Assistant-Turn",
                        sanitizedPrompt,
                        piiSanitizerService.sanitize(reply));
            } catch (Exception ex) {
                log.warn("Meko recordTrace fallback skipped: {}", ex.getMessage());
            }
        }

        List<String> actionNotes = buildActionNotes(intent, isSharedConsumerDatapack, datapackId);

        return new AssistantResponse(
                reply,
                datapackId.isBlank() ? "postgres-fallback" : datapackId,
                recalledTexts,
                savedMemory,
                recommendations,
                geminiReply.isPresent(),
                finalKbTexts,
                postgresPreferences,
                true,
                intent.intentMode(),
                actionNotes);
    }

    private List<String> buildPostgresPreferences(UUID consumerUserId, ConsumerContextResponse structured) {
        if (structured != null) {
            Set<String> prefs = new LinkedHashSet<>(structured.postgresAffinities());
            if (structured.hasSavedContext()) {
                if (!ContextFarmingPreference.ANY.name().equals(structured.farmingPreference())) {
                    prefs.add("Saved preference: " + structured.farmingPreference() + " farming");
                }
                if (!ContextBudgetBand.STANDARD.name().equals(structured.budgetBand())) {
                    prefs.add("Saved budget band: " + structured.budgetBand());
                }
                if (!structured.preferredCategories().isEmpty()) {
                    prefs.add("Saved categories: " + String.join(", ", structured.preferredCategories()));
                }
                if (!structured.preferredUnits().isEmpty()) {
                    prefs.add("Saved units: " + String.join(", ", structured.preferredUnits()));
                }
                if (!structured.qualityTags().isEmpty()) {
                    prefs.add("Saved quality tags: " + String.join(", ", structured.qualityTags()));
                }
                if (structured.sanitizedNote() != null && !structured.sanitizedNote().isBlank()) {
                    prefs.add("Saved preference note: " + structured.sanitizedNote());
                }
            }
            return List.copyOf(prefs);
        }

        Set<String> prefs = new LinkedHashSet<>();
        wishlistItemRepository.findPreferredCategoryNamesByUserId(consumerUserId)
                .forEach(cat -> prefs.add("Wishlist affinity (PostgreSQL): " + cat));
        orderItemRepository.findOrderedCategoryNamesByUserId(consumerUserId, OrderStatus.CANCELLED)
                .forEach(cat -> prefs.add("Past order affinity (PostgreSQL): " + cat));
        return List.copyOf(prefs);
    }

    private Optional<MekoContextLink> resolveConsumerLink(User consumer) {
        Optional<MekoContextLink> existing = contextLinkRepository.findByUserIdAndContextScope(
                consumer.getId(), MekoContextScope.CONSUMER_ASSISTANT);
        if (!configuredConsumerDatapackId.isBlank()) {
            if (existing.isPresent()) {
                MekoContextLink link = existing.get();
                if (!configuredConsumerDatapackId.equals(link.getDatapackId())) {
                    link.setDatapackId(configuredConsumerDatapackId);
                    link.setDatapackName(configuredDatapackLabel("agriconnect-consumer", configuredConsumerDatapackId));
                    return Optional.of(contextLinkRepository.saveAndFlush(link));
                }
                return existing;
            }
            MekoContextLink link = new MekoContextLink();
            link.setUser(consumer);
            link.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
            link.setDatapackId(configuredConsumerDatapackId);
            link.setDatapackName(configuredDatapackLabel("agriconnect-consumer", configuredConsumerDatapackId));
            return Optional.of(contextLinkRepository.saveAndFlush(link));
        }
        if (existing.isPresent()) {
            return existing;
        }
        try {
            if (!mekoGateway.isConfigured()) {
                return Optional.empty();
            }
            String shortId = consumer.getId().toString().substring(0, 8);
            MekoGateway.MekoDatapackInfo info = mekoGateway.ensureDatapack("agriconnect-consumer-" + shortId);
            if (info == null || info.id() == null || info.id().isBlank()) {
                return Optional.empty();
            }

            MekoContextLink link = new MekoContextLink();
            link.setUser(consumer);
            link.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
            link.setDatapackId(info.id());
            link.setDatapackName(info.name() != null ? info.name() : "agriconnect-consumer");
            return Optional.of(contextLinkRepository.saveAndFlush(link));
        } catch (Exception ex) {
            log.warn("Meko consumer datapack lookup fallback: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private String configuredDatapackLabel(String prefix, String datapackId) {
        return datapackId.length() >= 8 ? prefix + "-" + datapackId.substring(0, 8) : prefix + "-configured";
    }

    private List<PublicProductSummaryResponse> findRecommendedProducts(UUID consumerUserId,
                                                                       String prompt,
                                                                       List<String> contextTexts,
                                                                       ConsumerContextResponse structuredContext) {
        if (productIntelligenceService != null) {
            return productIntelligenceService.recommendForAssistant(
                    consumerUserId, prompt, contextTexts, structuredContext, 4);
        }
        String combined = (prompt + " " + String.join(" ", contextTexts)).toLowerCase(Locale.ROOT);
        FarmingType farmingType = resolvePreferredFarmingType(combined, structuredContext);

        BigDecimal maxPrice = (structuredContext != null
                && ContextBudgetBand.VALUE.name().equals(structuredContext.budgetBand()))
                ? VALUE_MAX_PRICE : null;
        Sort sort = (structuredContext != null
                && ContextBudgetBand.VALUE.name().equals(structuredContext.budgetBand()))
                ? Sort.by(Sort.Direction.ASC, "price")
                : Sort.by(Sort.Direction.DESC, "createdAt");

        String keyword = Arrays.stream(prompt.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(token -> token.length() >= 3 && !STOP_WORDS.contains(token) && !token.equals("organic"))
                .findFirst()
                .orElse(null);

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.publicCatalog(keyword, null, null, null, maxPrice, farmingType, true),
                PageRequest.of(0, 4, sort));

        if (result.isEmpty() && maxPrice != null) {
            result = productRepository.findAll(
                    ProductSpecifications.publicCatalog(keyword, null, null, null, null, farmingType, true),
                    PageRequest.of(0, 4, sort));
        }
        if (result.isEmpty()) {
            result = productRepository.findAll(
                    ProductSpecifications.publicCatalog(null, null, null, null, null, farmingType, true),
                    PageRequest.of(0, 4, sort));
        }

        List<UUID> ids = result.getContent().stream().map(Product::getId).toList();
        Map<UUID, String> images = ids.isEmpty()
                ? Map.of()
                : productImageRepository.findByProductIdInAndPrimaryImageTrue(ids).stream()
                        .collect(Collectors.toMap(img -> img.getProduct().getId(), ProductImage::getImageUrl, (a, b) -> a));

        return result.getContent().stream()
                .map(p -> publicProductMapper.toSummary(p, images.get(p.getId())))
                .toList();
    }

    private FarmingType resolvePreferredFarmingType(String combinedLower, ConsumerContextResponse structured) {
        if (structured != null && structured.hasSavedContext()) {
            if (ContextFarmingPreference.ORGANIC.name().equals(structured.farmingPreference())) {
                return FarmingType.ORGANIC;
            }
            if (ContextFarmingPreference.CONVENTIONAL.name().equals(structured.farmingPreference())) {
                return FarmingType.CONVENTIONAL;
            }
        }
        return combinedLower.contains("organic") ? FarmingType.ORGANIC : null;
    }

    private String buildDeterministicReply(ProductSearchSupport.ShoppingIntent intent,
                                           List<String> recalledTexts,
                                           List<String> kbTexts,
                                           List<String> postgresPreferences,
                                           List<PublicProductSummaryResponse> recommendations) {
        String memoryLead;
        if (!recalledTexts.isEmpty()) {
            memoryLead = "Using your remembered Meko preferences (" + recalledTexts.getFirst() + ")";
        } else if (!kbTexts.isEmpty()) {
            memoryLead = "Using approved AgriConnect seasonal context (" + kbTexts.getFirst() + ")";
        } else if (!postgresPreferences.isEmpty()) {
            memoryLead = "Using your private PostgreSQL shopping history (" + postgresPreferences.getFirst() + ")";
        } else {
            memoryLead = "Using live marketplace catalog truth";
        }

        if (recommendations.isEmpty()) {
            if (intent.maxPrice() != null) {
                return memoryLead + ", no in-stock items were found at or below INR "
                        + intent.maxPrice().toPlainString() + " right now — try increasing your budget or clearing filters.";
            }
            return memoryLead + ", no matching in-stock items were found right now — try clearing filters or checking back after farmers restock.";
        }

        if ("COMPARE".equals(intent.intentMode()) && recommendations.size() >= 2) {
            PublicProductSummaryResponse first = recommendations.get(0);
            PublicProductSummaryResponse second = recommendations.get(1);
            return String.format(
                    "%s, here is a factual comparison: %s (INR %s/%s, %s, %s, %s) vs %s (INR %s/%s, %s, %s, %s). Review both cards below to add your choice manually.",
                    memoryLead,
                    first.name(), first.price(), first.unit(), first.stockStatus(), first.farmName(),
                    first.organicVerified() ? "Organic Verified" : first.farmingType().name(),
                    second.name(), second.price(), second.unit(), second.stockStatus(), second.farmName(),
                    second.organicVerified() ? "Organic Verified" : second.farmingType().name());
        }

        if ("MEAL_BASKET".equals(intent.intentMode())) {
            BigDecimal oneEachTotal = recommendations.stream()
                    .map(PublicProductSummaryResponse::price)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            String itemsList = recommendations.stream()
                    .map(p -> p.name() + " (INR " + p.price() + "/" + p.unit() + ")")
                    .collect(Collectors.joining(", "));
            return String.format(
                    "%s, I assembled a basket idea of 1 unit each totaling INR %s across %s. Nothing is added to your cart automatically.",
                    memoryLead, oneEachTotal.toPlainString(), itemsList);
        }

        if ("BUDGET".equals(intent.intentMode()) && intent.maxPrice() != null) {
            String itemsList = recommendations.stream()
                    .map(p -> p.name() + " at INR " + p.price() + "/" + p.unit())
                    .collect(Collectors.joining(", "));
            return String.format(
                    "%s, here are in-stock picks within INR %s: %s.",
                    memoryLead, intent.maxPrice().toPlainString(), itemsList);
        }

        String names = recommendations.stream()
                .map(p -> p.name() + " (INR " + p.price() + "/" + p.unit() + " · " + p.farmName() + ")")
                .collect(Collectors.joining(", "));
        return memoryLead + ", here are top fresh in-stock farm picks for you: " + names + ".";
    }

    private List<String> buildActionNotes(
            ProductSearchSupport.ShoppingIntent intent,
            boolean isSharedConsumerDatapack,
            String datapackId) {
        List<String> notes = new ArrayList<>();
        notes.add("Suggestions use verified live catalog prices and stock; review and add items to cart manually.");
        if (isSharedConsumerDatapack || datapackId.isBlank()) {
            notes.add("Personal preferences stay private in PostgreSQL; shared Meko lookup uses anonymized knowledge base only.");
        } else {
            notes.add("Sanitized consumer context is isolated per-user with PII redaction.");
        }
        if (intent.maxPrice() != null) {
            notes.add("Applied budget ceiling: INR " + intent.maxPrice().toPlainString());
        }
        if (intent.locationHint() != null) {
            notes.add("Prioritized farms/products matching location: " + intent.locationHint());
        }
        return List.copyOf(notes);
    }
}
