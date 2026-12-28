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

        String sanitizedPrompt = piiSanitizerService.sanitize(request.prompt());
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
                ? "No exact keyword matches; suggest browsing all categories."
                : recommendations.stream()
                        .map(p -> p.name() + " (INR " + p.price() + "/" + p.unit() + " from " + p.farmName() + ")")
                        .collect(Collectors.joining(", "));

        Optional<String> geminiReply = geminiClient.generateText(String.format(
                "You are the AgriConnect farm shopping assistant. Keep reply concise (2-4 sentences).\n"
                        + "User query: %s\nApproved context & PostgreSQL affinities: %s\nMatching catalog items: %s",
                sanitizedPrompt, contextText, catalogSummary));

        String reply = geminiReply.orElseGet(() -> buildDeterministicReply(
                recalledTexts, finalKbTexts, postgresPreferences, recommendations));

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

        return new AssistantResponse(
                reply,
                datapackId.isBlank() ? "postgres-fallback" : datapackId,
                recalledTexts,
                savedMemory,
                recommendations,
                geminiReply.isPresent(),
                finalKbTexts,
                postgresPreferences,
                true);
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

    private String buildDeterministicReply(List<String> recalledTexts,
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
            memoryLead = "Using your current marketplace query";
        }

        if (recommendations.isEmpty()) {
            return memoryLead + ", no matching in-stock items were found right now — try clearing filters or checking back after farmers restock.";
        }

        String names = recommendations.stream()
                .map(PublicProductSummaryResponse::name)
                .collect(Collectors.joining(", "));
        return memoryLead + ", here are top fresh in-stock farm picks for you: " + names + ".";
    }
}
