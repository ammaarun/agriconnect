package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.AssistantResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.ConsumerAssistantService;
import com.agriconnect.backend.service.MekoGateway;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ConsumerAssistantServiceImpl implements ConsumerAssistantService {

    private static final String ASSISTANT_AGENT_ID = "agriconnect-consumer-assistant";
    private static final Set<String> STOP_WORDS = Set.of(
            "find", "show", "need", "want", "looking", "fresh", "please", "some", "best", "good",
            "recommend", "suggest", "products", "produce", "from", "with", "that", "this", "what");

    private final UserRepository userRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final PublicProductMapper publicProductMapper;
    private final MekoGateway mekoGateway;
    private final GeminiAdvisoryClient geminiClient;

    public ConsumerAssistantServiceImpl(UserRepository userRepository,
                                        MekoContextLinkRepository contextLinkRepository,
                                        ProductRepository productRepository,
                                        ProductImageRepository productImageRepository,
                                        PublicProductMapper publicProductMapper,
                                        MekoGateway mekoGateway,
                                        GeminiAdvisoryClient geminiClient) {
        this.userRepository = userRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.publicProductMapper = publicProductMapper;
        this.mekoGateway = mekoGateway;
        this.geminiClient = geminiClient;
    }

    @Override
    @Transactional
    public AssistantResponse ask(UUID consumerUserId, AssistantQueryRequest request) {
        User consumer = userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));

        MekoContextLink link = ensureConsumerLink(consumer);

        String savedMemory = null;
        if (request.preferenceNote() != null && !request.preferenceNote().isBlank()) {
            String note = "Consumer preference: " + request.preferenceNote().trim();
            mekoGateway.addMemory(
                    link.getDatapackId(),
                    ASSISTANT_AGENT_ID,
                    note,
                    Map.of("kind", "consumer_preference"));
            savedMemory = note;
        }

        List<MekoGateway.MekoMemoryHit> recalledHits = mekoGateway.searchMemories(
                link.getDatapackId(),
                ASSISTANT_AGENT_ID,
                request.prompt().trim());

        List<String> recalledTexts = recalledHits.stream()
                .map(MekoGateway.MekoMemoryHit::text)
                .limit(5)
                .toList();

        List<PublicProductSummaryResponse> recommendations = findRecommendedProducts(request.prompt(), recalledTexts);

        String contextText = recalledTexts.isEmpty()
                ? "None yet"
                : String.join("; ", recalledTexts);
        String catalogSummary = recommendations.isEmpty()
                ? "No exact keyword matches; suggest browsing all categories."
                : recommendations.stream()
                        .map(p -> p.name() + " (INR " + p.price() + "/" + p.unit() + " from " + p.farmName() + ")")
                        .collect(Collectors.joining(", "));

        Optional<String> geminiReply = geminiClient.generateText(String.format(
                "You are the AgriConnect farm shopping assistant. Keep reply concise (2-4 sentences).\n"
                        + "User query: %s\nRecalled preferences from Meko: %s\nMatching catalog items: %s",
                request.prompt().trim(), contextText, catalogSummary));

        String reply = geminiReply.orElseGet(() -> buildDeterministicReply(recalledTexts, recommendations));

        mekoGateway.recordTrace(
                link.getDatapackId(),
                ASSISTANT_AGENT_ID,
                "Shopping-Assistant-Turn",
                request.prompt().trim(),
                reply);

        return new AssistantResponse(
                reply,
                link.getDatapackId(),
                recalledTexts,
                savedMemory,
                recommendations,
                geminiReply.isPresent());
    }

    private MekoContextLink ensureConsumerLink(User consumer) {
        return contextLinkRepository.findByUserIdAndContextScope(
                        consumer.getId(), MekoContextScope.CONSUMER_ASSISTANT)
                .orElseGet(() -> {
                    String shortId = consumer.getId().toString().substring(0, 8);
                    MekoGateway.MekoDatapackInfo info = mekoGateway.ensureDatapack("agriconnect-consumer-" + shortId);

                    MekoContextLink link = new MekoContextLink();
                    link.setUser(consumer);
                    link.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
                    link.setDatapackId(info.id());
                    link.setDatapackName(info.name());
                    return contextLinkRepository.saveAndFlush(link);
                });
    }

    private List<PublicProductSummaryResponse> findRecommendedProducts(String prompt, List<String> recalledTexts) {
        String combined = (prompt + " " + String.join(" ", recalledTexts)).toLowerCase(Locale.ROOT);
        FarmingType farmingType = combined.contains("organic") ? FarmingType.ORGANIC : null;

        String keyword = Arrays.stream(prompt.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(token -> token.length() >= 3 && !STOP_WORDS.contains(token) && !token.equals("organic"))
                .findFirst()
                .orElse(null);

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.publicCatalog(keyword, null, null, null, null, farmingType, true),
                PageRequest.of(0, 4, Sort.by(Sort.Direction.DESC, "createdAt")));

        if (result.isEmpty()) {
            result = productRepository.findAll(
                    ProductSpecifications.publicCatalog(null, null, null, null, null, farmingType, true),
                    PageRequest.of(0, 4, Sort.by(Sort.Direction.DESC, "createdAt")));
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

    private String buildDeterministicReply(List<String> recalledTexts,
                                           List<PublicProductSummaryResponse> recommendations) {
        String memoryLead = recalledTexts.isEmpty()
                ? "Using your current marketplace query"
                : "Using your remembered Meko preferences (" + recalledTexts.getFirst() + ")";

        if (recommendations.isEmpty()) {
            return memoryLead + ", no matching in-stock items were found right now — try clearing filters or checking back after farmers restock.";
        }

        String names = recommendations.stream()
                .map(PublicProductSummaryResponse::name)
                .collect(Collectors.joining(", "));
        return memoryLead + ", here are top fresh in-stock farm picks for you: " + names + ".";
    }
}
