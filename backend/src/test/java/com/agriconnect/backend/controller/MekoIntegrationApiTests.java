package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.entity.Wishlist;
import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MarketingCampaignRepository;
import com.agriconnect.backend.repository.MekoContextArtifactRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.SearchTopicDailyCountRepository;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.repository.WishlistRepository;
import com.agriconnect.backend.service.ContextIdentityService;
import com.agriconnect.backend.service.DemandAggregationService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import com.agriconnect.backend.service.impl.AgenticMarketingServiceImpl;
import com.agriconnect.backend.service.impl.ConsumerAssistantServiceImpl;
import com.agriconnect.backend.service.impl.GeminiAdvisoryClient;
import com.agriconnect.backend.dto.AssistantQueryRequest;
import com.agriconnect.backend.dto.CreateCampaignRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "app.meko.consumer-datapack-id=",
        "app.meko.farmer-datapack-id="
})
class MekoIntegrationApiTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private FarmerProfileRepository farmerProfileRepository;
    @Autowired
    private ConsumerProfileRepository consumerProfileRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private WishlistRepository wishlistRepository;
    @Autowired
    private WishlistItemRepository wishlistItemRepository;
    @Autowired
    private MekoContextLinkRepository contextLinkRepository;
    @Autowired
    private MekoContextArtifactRepository contextArtifactRepository;
    @Autowired
    private UserContextPreferenceRepository userContextPreferenceRepository;
    @Autowired
    private SearchTopicDailyCountRepository searchTopicDailyCountRepository;
    @Autowired
    private MarketingCampaignRepository campaignRepository;
    @Autowired
    private ContextIdentityService contextIdentityService;
    @Autowired
    private OrderItemRepository orderItemRepository;
    @Autowired
    private ProductImageRepository productImageRepository;
    @Autowired
    private PublicProductMapper publicProductMapper;
    @Autowired
    private PiiSanitizerService piiSanitizerService;
    @Autowired
    private DemandAggregationService demandAggregationService;
    @Autowired
    private GeminiAdvisoryClient geminiClient;

    @MockitoBean
    private MekoGateway mekoGateway;

    private User adminUser;
    private User farmerUser;
    private User consumerUser;
    private Product organicMango;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setEmail("meko-admin-" + UUID.randomUUID() + "@test.com");
        adminUser.setPasswordHash("hash");
        adminUser.setFullName("Meko Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser = userRepository.saveAndFlush(adminUser);

        farmerUser = new User();
        farmerUser.setEmail("meko-farmer-" + UUID.randomUUID() + "@test.com");
        farmerUser.setPasswordHash("hash");
        farmerUser.setFullName("Meko Farmer");
        farmerUser.setRole(Role.FARMER);
        farmerUser = userRepository.saveAndFlush(farmerUser);

        FarmerProfile farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Kaveri Mango Orchard");
        farmer.setCity("Ramanagara");
        farmer.setState("Karnataka");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.saveAndFlush(farmer);

        consumerUser = new User();
        consumerUser.setEmail("meko-consumer-" + UUID.randomUUID() + "@test.com");
        consumerUser.setPasswordHash("hash");
        consumerUser.setFullName("Meko Consumer");
        consumerUser.setRole(Role.CONSUMER);
        consumerUser = userRepository.saveAndFlush(consumerUser);

        ConsumerProfile consumerProfile = new ConsumerProfile();
        consumerProfile.setUser(consumerUser);
        consumerProfileRepository.saveAndFlush(consumerProfile);

        Category category = new Category();
        category.setName("Meko Fruits " + UUID.randomUUID());
        category.setSlug("meko-fruits-" + UUID.randomUUID());
        category.setActive(true);
        category = categoryRepository.saveAndFlush(category);

        organicMango = new Product();
        organicMango.setFarmer(farmer);
        organicMango.setCategory(category);
        organicMango.setName("Badami Organic Mango");
        organicMango.setPrice(new BigDecimal("180.00"));
        organicMango.setUnit(MeasurementUnit.KG);
        organicMango.setAvailableQuantity(new BigDecimal("8.00"));
        organicMango.setFarmingType(FarmingType.ORGANIC);
        organicMango.setOrganicVerified(true);
        organicMango.setApprovalStatus(ApprovalStatus.APPROVED);
        organicMango.setActive(true);
        organicMango = productRepository.saveAndFlush(organicMango);
    }

    private JwtRequestPostProcessor jwtFor(User user) {
        return jwt()
                .jwt(b -> b.subject(user.getId().toString())
                        .claim("email", user.getEmail())
                        .claim("role", user.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    @Test
    void mekoStatusReturnsGatewayStateForFarmerAndIsForbiddenForConsumer() throws Exception {
        when(mekoGateway.checkConnection()).thenReturn(
                new MekoGateway.MekoConnectionStatus(true, true, "https://mcp.mekodata.ai/mcp", 2, 49, "Connected"));

        mockMvc.perform(get("/api/farmer/marketing/status").with(jwtFor(farmerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.toolCount").value(49));

        mockMvc.perform(get("/api/farmer/marketing/status").with(jwtFor(consumerUser)))
                .andExpect(status().isForbidden());
    }

    @Test
    void farmerMarketingRunsCycle1OutcomeAndAdaptsCycle2UsingMekoMemory() throws Exception {
        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("dp-farm-001", "agriconnect-farm"));
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(List.of(), List.of(), List.of()));
        when(mekoGateway.searchMemories(anyString(), anyString(), anyString()))
                .thenReturn(List.of())
                .thenReturn(List.of(new MekoGateway.MekoMemoryHit(
                        "mem-1", "Cycle 1 Outcome Learning: price discount drove repeat orders")));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("ok");
        when(mekoGateway.addMemoryTracked(anyString(), anyString(), nullable(String.class), anyString(), anyMap()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-1", "conv-farm-1", "farm-key", "ok"));
        when(mekoGateway.updateMemory(anyString(), anyString(), nullable(String.class), anyString(), anyString()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-1", "conv-farm-1", "farm-key", "updated"));

        // Cycle 1
        String cycle1Resp = mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Launch summer mango season"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cycleNumber").value(1))
                .andExpect(jsonPath("$.mekoDatapackId").value("dp-farm-001"))
                .andExpect(jsonPath("$.recommendedDiscountPct").value(5.00))
                .andReturn().getResponse().getContentAsString();

        JsonNode cycle1Json = objectMapper.readTree(cycle1Resp);
        String campaignId = cycle1Json.path("id").asString();

        // Record outcome -> saves learning in Meko
        mockMvc.perform(post("/api/farmer/marketing/campaigns/" + campaignId + "/outcome")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "conversionsCount": 24,
                                  "revenueImpact": 6400.00,
                                  "outcomeNotes": "Buyers responded to price discount and weekend delivery"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.conversionsCount").value(24));

        // Cycle 2 recalls Cycle 1 Meko memory and adjusts discount to 12.00%
        mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Maximize repeat orders for Cycle 2"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cycleNumber").value(2))
                .andExpect(jsonPath("$.recommendedDiscountPct").value(12.00))
                .andExpect(jsonPath("$.mekoLearningsUsed").value(
                        "Cycle 1 Outcome Learning: price discount drove repeat orders"));

        verify(mekoGateway, atLeastOnce()).recordTrace(any(), any(), any(), any(), any());
    }

    @Test
    void consumerAssistantSanitizesPiiIncludesPostgresPreferencesAndQueriesContextSearch() throws Exception {
        Wishlist wishlist = new Wishlist();
        wishlist.setUser(consumerUser);
        wishlist = wishlistRepository.saveAndFlush(wishlist);

        WishlistItem wi = new WishlistItem();
        wi.setWishlist(wishlist);
        wi.setProduct(organicMango);
        wishlistItemRepository.saveAndFlush(wi);

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("dp-consumer-001", "agriconnect-consumer"));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("mem-ok");
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(
                        List.of(),
                        List.of(new MekoGateway.MekoContextHit("memory", "m1", "Consumer preference: Prefer organic mango", "memory")),
                        List.of(new MekoGateway.MekoContextHit("knowledge_base", "kb1", "Fresh organic mango harvest active", "hybrid"))));

        mockMvc.perform(post("/api/consumer/assistant/ask")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Find me fresh organic mango, email me at buyer@secret.com",
                                  "preferenceNote": "Prefer organic mango, phone 9876543210"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datapackId").value("dp-consumer-001"))
                .andExpect(jsonPath("$.piiSanitized").value(true))
                .andExpect(jsonPath("$.memorySaved", not(containsString("9876543210"))))
                .andExpect(jsonPath("$.memoriesRecalled[0]").value("Consumer preference: Prefer organic mango"))
                .andExpect(jsonPath("$.knowledgeBaseHits[0]").value("Fresh organic mango harvest active"))
                .andExpect(jsonPath("$.postgresPreferences[0]", containsString("Wishlist affinity")))
                .andExpect(jsonPath("$.recommendedProducts[0].name").value("Badami Organic Mango"));

        verify(mekoGateway).addMemory(anyString(), anyString(),
                argThat(text -> !text.contains("9876543210") && text.contains("[REDACTED_PHONE]")),
                anyMap());

        mockMvc.perform(post("/api/consumer/assistant/ask")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "prompt": "Hello" }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void contextBridgePublishesSanitizedBriefAndFarmerRetrievesDemandInsights() throws Exception {
        Wishlist wishlist = new Wishlist();
        wishlist.setUser(consumerUser);
        wishlist = wishlistRepository.saveAndFlush(wishlist);

        WishlistItem wi = new WishlistItem();
        wi.setWishlist(wishlist);
        wi.setProduct(organicMango);
        wishlistItemRepository.saveAndFlush(wi);

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-farm-fd9c0875"));
        when(mekoGateway.uploadKnowledgeBaseMarkdown(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new MekoGateway.MekoKbUploadResult("kb-doc-1", false, "INDEXING", "Uploaded"));
        when(mekoGateway.uploadKnowledgeBaseMarkdownTracked(anyString(), anyString(), nullable(String.class), anyString(), anyString()))
                .thenReturn(new MekoGateway.MekoKbUploadResult("kb-doc-1", false, "INDEXING", "Uploaded", "doc-kb-1", "conv-bridge-1"));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("mem-ok");
        when(mekoGateway.addMemoryTracked(anyString(), anyString(), nullable(String.class), anyString(), anyMap()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-bridge-1", "conv-bridge-1", "agriconnect-context-bridge", "ok"));
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(
                        List.of(),
                        List.of(),
                        List.of(new MekoGateway.MekoContextHit(
                                "knowledge_base", "kb-doc-1",
                                "Approved Consumer Demand Brief: High organic fruit wishlist interest", "hybrid"))));

        // Non-admin forbidden on admin bridge endpoints
        mockMvc.perform(get("/api/admin/context-bridge/preview").with(jwtFor(farmerUser)))
                .andExpect(status().isForbidden());

        // Ensure farmer has a linked datapack in DB for fallback resolution
        mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Seed link"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/admin/context-bridge/publish").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.piiCheckPassed").value(true))
                .andExpect(jsonPath("$.publishSucceeded").value(true))
                .andExpect(jsonPath("$.kbUploadStatus").value("INDEXING"))
                .andExpect(jsonPath("$.sanitizedMarkdownBrief", not(containsString(consumerUser.getEmail()))));

        mockMvc.perform(get("/api/farmer/marketing/demand-insights").with(jwtFor(farmerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyFiltered").value(true))
                .andExpect(jsonPath("$.mekoKnowledgeBaseHits[0]", containsString("High organic fruit wishlist interest")))
                .andExpect(jsonPath("$.lowStockAlerts[0]", containsString("Badami Organic Mango")));
    }

    @Test
    void contextBridgeReportsUnsuccessfulPublishWhenMekoUploadFails() throws Exception {
        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-farm-fd9c0875"));
        when(mekoGateway.uploadKnowledgeBaseMarkdown(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new InvalidStateException("Meko upload temporarily unavailable"));
        when(mekoGateway.uploadKnowledgeBaseMarkdownTracked(anyString(), anyString(), nullable(String.class), anyString(), anyString()))
                .thenThrow(new InvalidStateException("Meko upload temporarily unavailable"));

        // Ensure farmer has linked datapack
        mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Seed link for failure test"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/admin/context-bridge/publish").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishSucceeded").value(false))
                .andExpect(jsonPath("$.kbUploadStatus").value("MEKO_PUBLISH_FAILED"));
    }

    @Test
    void mekoFailureFallbackStillServesConsumerAssistantAndFarmerWorkflows() throws Exception {
        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenThrow(new InvalidStateException("Simulated Meko MCP outage"));
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenThrow(new InvalidStateException("Simulated Meko MCP outage"));

        mockMvc.perform(post("/api/consumer/assistant/ask")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Need organic mango",
                                  "preferenceNote": "Prefer morning harvest"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datapackId").value("postgres-fallback"))
                .andExpect(jsonPath("$.piiSanitized").value(true))
                .andExpect(jsonPath("$.recommendedProducts[0].name").value("Badami Organic Mango"));

        mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Harvest clearance fallback check"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mekoDatapackId").value("local-postgres-fallback"))
                .andExpect(jsonPath("$.cycleNumber").value(1));

        mockMvc.perform(get("/api/farmer/marketing/demand-insights").with(jwtFor(farmerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyFiltered").value(true))
                .andExpect(jsonPath("$.mekoConnected").value(false))
                .andExpect(jsonPath("$.lowStockAlerts[0]", containsString("Badami Organic Mango")));
    }

    @Test
    void configuredDatapacksSyncStaleLinksAndIsolateSharedConsumerMemories() {
        MekoContextLink staleConsumer = new MekoContextLink();
        staleConsumer.setUser(consumerUser);
        staleConsumer.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
        staleConsumer.setDatapackId("stale-consumer-id");
        staleConsumer.setDatapackName("stale-consumer");
        contextLinkRepository.saveAndFlush(staleConsumer);

        MekoContextLink staleFarmer = new MekoContextLink();
        staleFarmer.setUser(farmerUser);
        staleFarmer.setContextScope(MekoContextScope.FARM_MARKETING);
        staleFarmer.setDatapackId("stale-farmer-id");
        staleFarmer.setDatapackName("stale-farmer");
        contextLinkRepository.saveAndFlush(staleFarmer);

        String configuredConsumerDp = "0a2c5d13-e487-44c6-86aa-4ddf901659fd";
        String configuredFarmerDp = "cd68a915-42d8-4d82-b12f-02b699d56c38";

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(
                        List.of(),
                        List.of(new MekoGateway.MekoContextHit("memory", "m-other", "Should not surface to shared consumer", "memory")),
                        List.of(new MekoGateway.MekoContextHit("knowledge_base", "kb-1", "Seasonal organic mango harvest active", "hybrid"))));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("ok");
        when(mekoGateway.addMemoryTracked(anyString(), anyString(), nullable(String.class), anyString(), anyMap()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-1", "conv-farm-1", "farm-key", "ok"));
        when(mekoGateway.updateMemory(anyString(), anyString(), nullable(String.class), anyString(), anyString()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-1", "conv-farm-1", "farm-key", "updated"));

        ConsumerAssistantServiceImpl configuredConsumerService = new ConsumerAssistantServiceImpl(
                userRepository, contextLinkRepository, productRepository, productImageRepository,
                orderItemRepository, wishlistItemRepository, publicProductMapper, mekoGateway,
                geminiClient, piiSanitizerService, demandAggregationService, configuredConsumerDp);

        var consumerReply = configuredConsumerService.ask(
                consumerUser.getId(),
                new AssistantQueryRequest("Need fresh organic mango", "My private preference note"));

        assertThat(consumerReply.datapackId()).isEqualTo(configuredConsumerDp);
        assertThat(consumerReply.memoriesRecalled()).isEmpty();
        assertThat(consumerReply.knowledgeBaseHits()).containsExactly("Seasonal organic mango harvest active");
        verify(mekoGateway).contextSearch(
                eq(configuredConsumerDp), anyString(), anyString(), eq("knowledge_base"), anyInt());
        verify(mekoGateway, never()).addMemory(eq(configuredConsumerDp), anyString(), anyString(), anyMap());
        verify(mekoGateway, never()).recordTrace(eq(configuredConsumerDp), anyString(), anyString(), anyString(), anyString());

        AgenticMarketingServiceImpl configuredFarmerService = new AgenticMarketingServiceImpl(
                farmerProfileRepository, productRepository, campaignRepository, contextLinkRepository,
                mekoGateway, geminiClient, piiSanitizerService, demandAggregationService, configuredFarmerDp);

        var farmerCampaign = configuredFarmerService.generateCampaign(
                farmerUser.getId(),
                new CreateCampaignRequest(organicMango.getId(), "Promote summer organic mango", null));

        assertThat(farmerCampaign.mekoDatapackId()).isEqualTo(configuredFarmerDp);
        verify(mekoGateway).contextSearch(
                eq(configuredFarmerDp), anyString(), anyString(), eq("auto"), anyInt());
    }

    @Test
    void consumerContextLifecycleIsPrivateSanitizedAndIsolatedAcrossUsers() throws Exception {
        User otherConsumer = new User();
        otherConsumer.setEmail("other-consumer-" + UUID.randomUUID() + "@test.com");
        otherConsumer.setPasswordHash("hash");
        otherConsumer.setFullName("Other Consumer");
        otherConsumer.setRole(Role.CONSUMER);
        otherConsumer = userRepository.saveAndFlush(otherConsumer);
        ConsumerProfile otherProfile = new ConsumerProfile();
        otherProfile.setUser(otherConsumer);
        consumerProfileRepository.saveAndFlush(otherProfile);

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("0a2c5d13-e487-44c6-86aa-4ddf901659fd", "agriconnect-consumer-c5b07f35"));

        // Consumer A saves structured context containing PII injection -> redacted & stored in PostgreSQL only
        mockMvc.perform(put("/api/consumer/assistant/context")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "farmingPreference": "ORGANIC",
                                  "budgetBand": "VALUE",
                                  "preferredCategories": ["Meko Fruits"],
                                  "preferredUnits": ["KG"],
                                  "qualityTags": ["pesticide-free"],
                                  "note": "Call me at 9876543210 or email buyer@secret.com for fresh harvest"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSavedContext").value(true))
                .andExpect(jsonPath("$.farmingPreference").value("ORGANIC"))
                .andExpect(jsonPath("$.budgetBand").value("VALUE"))
                .andExpect(jsonPath("$.preferredUnits[0]").value("KG"))
                .andExpect(jsonPath("$.sanitizedNote", not(containsString("9876543210"))))
                .andExpect(jsonPath("$.sanitizedNote", not(containsString("buyer@secret.com"))))
                .andExpect(jsonPath("$.privateToAccount").value(true));

        // Update bumps version cleanly
        mockMvc.perform(put("/api/consumer/assistant/context")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "farmingPreference": "ORGANIC",
                                  "budgetBand": "STANDARD",
                                  "preferredCategories": ["Meko Fruits"],
                                  "preferredUnits": ["KG"],
                                  "qualityTags": ["pesticide-free", "fresh-harvest"],
                                  "note": "Weekend organic boxes"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        // Negative privacy test: Consumer B NEVER sees Consumer A's saved preferences
        mockMvc.perform(get("/api/consumer/assistant/context").with(jwtFor(otherConsumer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSavedContext").value(false))
                .andExpect(jsonPath("$.qualityTags", hasSize(0)))
                .andExpect(jsonPath("$.sanitizedNote").isEmpty());

        // Consumer A clears/forgets context cleanly
        mockMvc.perform(delete("/api/consumer/assistant/context").with(jwtFor(consumerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSavedContext").value(false))
                .andExpect(jsonPath("$.version").value(0));

        // Negative RBAC & validation tests
        mockMvc.perform(get("/api/consumer/assistant/context")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/consumer/assistant/context").with(jwtFor(farmerUser))).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/consumer/assistant/context")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "preferredUnits": ["INVALID_UNIT"] }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void farmerContextUsesHmacIsolationCapsDiscountUpdatesInPlaceAndDeletesOnReset() throws Exception {
        User farmerBUser = new User();
        farmerBUser.setEmail("farmer-b-" + UUID.randomUUID() + "@test.com");
        farmerBUser.setPasswordHash("hash");
        farmerBUser.setFullName("Farmer B");
        farmerBUser.setRole(Role.FARMER);
        farmerBUser = userRepository.saveAndFlush(farmerBUser);

        FarmerProfile farmerB = new FarmerProfile();
        farmerB.setUser(farmerBUser);
        farmerB.setFarmName("Sahyadri Honey Farm");
        farmerB.setAddressLine("Secret Lane 99");
        farmerB.setPincode("560099");
        farmerB.setState("Karnataka");
        farmerB.setApprovalStatus(ApprovalStatus.APPROVED);
        farmerProfileRepository.saveAndFlush(farmerB);

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-farm-fd9c0875"));
        when(mekoGateway.contextSearch(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new MekoGateway.MekoContextSearchResult(List.of(), List.of(), List.of()));
        when(mekoGateway.searchMemories(anyString(), anyString(), anyString()))
                .thenReturn(List.of(new MekoGateway.MekoMemoryHit("mem-1", "price discount boosted repeat buyers")));
        when(mekoGateway.addMemoryTracked(anyString(), anyString(), nullable(String.class), anyString(), anyMap()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-cycle-1", "conv-farm-iso", "farm-scope", "ok"));
        when(mekoGateway.updateMemory(anyString(), anyString(), nullable(String.class), eq("mem-farm-cycle-1"), anyString()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-farm-cycle-1", "conv-farm-iso", "farm-scope", "updated"));
        when(mekoGateway.deleteMemory(anyString(), anyString(), anyString(), eq("mem-farm-cycle-1")))
                .thenReturn(new MekoGateway.MekoDeleteResult(true, false, "conv-farm-iso", "DELETED", "Deleted"));

        // Configure Farmer A context with 7% margin cap
        String ctxAJson = mockMvc.perform(put("/api/farmer/marketing/context")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetSegmentHint": "Weekend Organic Buyers",
                                  "maxAcceptableDiscountPct": 7.00,
                                  "seasonalFocus": "Summer Mango Harvest",
                                  "note": "Do not expose owner email farmer@secret.com"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.opaqueAgentKey").value(org.hamcrest.Matchers.startsWith("farm-")))
                .andExpect(jsonPath("$.sanitizedNote", not(containsString("farmer@secret.com"))))
                .andReturn().getResponse().getContentAsString();
        String keyA = objectMapper.readTree(ctxAJson).path("opaqueAgentKey").asString();

        // Farmer B gets a distinct opaque key and zero leakage of street/pincode/Farmer A hints
        String ctxBJson = mockMvc.perform(get("/api/farmer/marketing/context").with(jwtFor(farmerBUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coarseRegion").value("Karnataka"))
                .andExpect(jsonPath("$.coarseRegion", not(containsString("Secret Lane 99"))))
                .andReturn().getResponse().getContentAsString();
        String keyB = objectMapper.readTree(ctxBJson).path("opaqueAgentKey").asString();
        assertThat(keyB).isNotEqualTo(keyA);

        // Generate campaign under Farmer A -> capped at 7.00% despite Meko memory suggesting 12.00%
        String cResp = mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Protect margin on Cycle 1 mango campaign"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recommendedDiscountPct").value(7.00))
                .andReturn().getResponse().getContentAsString();
        String campaignId = objectMapper.readTree(cResp).path("id").asString();

        verify(mekoGateway).addMemoryTracked(
                eq("cd68a915-42d8-4d82-b12f-02b699d56c38"),
                eq(keyA),
                nullable(String.class),
                argThat(t -> !t.contains(farmerUser.getEmail())),
                anyMap());

        // Recording outcome updates tracked Meko memory IN PLACE via memory_update and withholds raw INR revenue
        mockMvc.perform(post("/api/farmer/marketing/campaigns/" + campaignId + "/outcome")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "conversionsCount": 25,
                                  "revenueImpact": 9450.00,
                                  "outcomeNotes": "Strong repeat rate from Weekend Buyers"
                                }
                                """))
                .andExpect(status().isOk());

        verify(mekoGateway).updateMemory(
                eq("cd68a915-42d8-4d82-b12f-02b699d56c38"),
                eq(keyA),
                eq("conv-farm-iso"),
                eq("mem-farm-cycle-1"),
                argThat(t -> !t.contains("9450") && t.contains("HIGH_CONVERSION")));

        // Negative RBAC: Farmer B cannot record outcome for Farmer A's campaign or access admin artifacts
        mockMvc.perform(post("/api/farmer/marketing/campaigns/" + campaignId + "/outcome")
                        .with(jwtFor(farmerBUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "conversionsCount": 1, "revenueImpact": 10.00, "outcomeNotes": "Tamper attempt" }
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/context-bridge/expire-stale").with(jwtFor(farmerUser)))
                .andExpect(status().isForbidden());

        // Resetting Farmer A context rotates HMAC key AND deletes Meko memory using stored conversation_id
        mockMvc.perform(delete("/api/farmer/marketing/context").with(jwtFor(farmerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rotationNonce").value(2))
                .andExpect(jsonPath("$.opaqueAgentKey", not(org.hamcrest.Matchers.equalTo(keyA))));

        verify(mekoGateway).deleteMemory(
                eq("cd68a915-42d8-4d82-b12f-02b699d56c38"),
                eq(keyA),
                eq("conv-farm-iso"),
                eq("mem-farm-cycle-1"));
    }

    @Test
    void contextBridgeEnforcesKAnonymityPublishesIdempotentlyAndReconcilesExpiredDocs() throws Exception {
        // Seed ONLY 1 consumer wishlist -> below minDistinctConsumers=3 and minDistinctFarms=2
        Wishlist wishlist = new Wishlist();
        wishlist.setUser(consumerUser);
        wishlist = wishlistRepository.saveAndFlush(wishlist);
        WishlistItem wi = new WishlistItem();
        wi.setWishlist(wishlist);
        wi.setProduct(organicMango);
        wishlistItemRepository.saveAndFlush(wi);

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-farm-fd9c0875"));
        when(mekoGateway.uploadKnowledgeBaseMarkdownTracked(anyString(), anyString(), nullable(String.class), anyString(), anyString()))
                .thenReturn(new MekoGateway.MekoKbUploadResult("kb-v2-key", false, "INDEXING", "Uploaded", "doc-v2-1", "conv-bridge-1"));
        when(mekoGateway.addMemoryTracked(anyString(), anyString(), nullable(String.class), anyString(), anyMap()))
                .thenReturn(new MekoGateway.MekoMemoryMutationResult("mem-bridge-1", "conv-bridge-1", "agriconnect-context-bridge", "ok"));
        when(mekoGateway.deleteKnowledgeBaseDocument(anyString(), anyString(), eq("conv-bridge-1"), eq("doc-v2-1")))
                .thenReturn(new MekoGateway.MekoDeleteResult(true, false, "conv-bridge-1", "DELETED", "Deleted"));

        // Seed farmer context link for fallback datapack resolution
        mockMvc.perform(post("/api/farmer/marketing/campaigns/generate")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetProductId": "%s",
                                  "objective": "Seed link for k-anonymity test"
                                }
                                """.formatted(organicMango.getId())))
                .andExpect(status().isCreated());

        // 1. Preview suppresses low-contributor granular counts
        mockMvc.perform(get("/api/admin/context-bridge/preview").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demandSignals[0].privacySuppressed").value(true))
                .andExpect(jsonPath("$.demandSignals[0].demandStrength").value("SUPPRESSED_LOW_K"))
                .andExpect(jsonPath("$.demandSignals[0].wishlistCount").value(0));

        // 2. First publish uploads once
        mockMvc.perform(post("/api/admin/context-bridge/publish").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishSucceeded").value(true))
                .andExpect(jsonPath("$.idempotentReuse").value(false));

        // 3. Second publish on unchanged demand is idempotent (no duplicate KB upload)
        mockMvc.perform(post("/api/admin/context-bridge/publish").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishSucceeded").value(true))
                .andExpect(jsonPath("$.idempotentReuse").value(true))
                .andExpect(jsonPath("$.kbUploadStatus").value("ALREADY_CURRENT_IDEMPOTENT"));

        verify(mekoGateway, times(1)).uploadKnowledgeBaseMarkdownTracked(
                anyString(), anyString(), nullable(String.class), anyString(), anyString());

        // 4. Mark tracked KB artifact expired -> manual reconcile calls knowledgebase_delete_document using stored conversation_id
        var kbArtifacts = contextArtifactRepository.findAll().stream()
                .filter(a -> a.getArtifactType() == com.agriconnect.backend.enums.MekoArtifactType.KB_DOCUMENT)
                .toList();
        assertThat(kbArtifacts).hasSize(1);
        var kbArtifact = kbArtifacts.getFirst();
        kbArtifact.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        contextArtifactRepository.saveAndFlush(kbArtifact);

        mockMvc.perform(post("/api/admin/context-bridge/expire-stale").with(jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markedExpiredCount").value(1))
                .andExpect(jsonPath("$.confirmedDeletedCount").value(1));

        verify(mekoGateway).deleteKnowledgeBaseDocument(
                eq("cd68a915-42d8-4d82-b12f-02b699d56c38"),
                eq("agriconnect-context-bridge"),
                eq("conv-bridge-1"),
                eq("doc-v2-1"));
    }
}
