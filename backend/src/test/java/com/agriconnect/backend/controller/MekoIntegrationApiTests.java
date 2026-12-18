package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.MekoGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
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

    @MockitoBean
    private MekoGateway mekoGateway;

    private User farmerUser;
    private User consumerUser;
    private Product organicMango;

    @BeforeEach
    void setUp() {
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
        organicMango.setAvailableQuantity(new BigDecimal("40.00"));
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
                new MekoGateway.MekoConnectionStatus(true, true, "https://mcp.mekodata.ai/mcp", 2, 23, "Connected"));

        mockMvc.perform(get("/api/farmer/marketing/status").with(jwtFor(farmerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.toolCount").value(23));

        mockMvc.perform(get("/api/farmer/marketing/status").with(jwtFor(consumerUser)))
                .andExpect(status().isForbidden());
    }

    @Test
    void farmerMarketingRunsCycle1OutcomeAndAdaptsCycle2UsingMekoMemory() throws Exception {
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("dp-farm-001", "agriconnect-farm"));
        when(mekoGateway.searchMemories(anyString(), anyString(), anyString()))
                .thenReturn(List.of())
                .thenReturn(List.of(new MekoGateway.MekoMemoryHit(
                        "mem-1", "Cycle 1 Outcome Learning: price discount drove repeat orders")));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("ok");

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
                .andExpect(jsonPath("$.recommendedDiscountPct").value(8.00))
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
    void consumerAssistantPersistsPreferenceAndReturnsMatchedProducts() throws Exception {
        when(mekoGateway.ensureDatapack(anyString()))
                .thenReturn(new MekoGateway.MekoDatapackInfo("dp-consumer-001", "agriconnect-consumer"));
        when(mekoGateway.addMemory(anyString(), anyString(), anyString(), anyMap())).thenReturn("mem-ok");
        when(mekoGateway.searchMemories(anyString(), anyString(), anyString()))
                .thenReturn(List.of(new MekoGateway.MekoMemoryHit("mem-pref", "Consumer preference: Prefer organic mango")));

        mockMvc.perform(post("/api/consumer/assistant/ask")
                        .with(jwtFor(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Find me fresh organic mango",
                                  "preferenceNote": "Prefer organic mango"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datapackId").value("dp-consumer-001"))
                .andExpect(jsonPath("$.memoriesRecalled[0]").value("Consumer preference: Prefer organic mango"))
                .andExpect(jsonPath("$.recommendedProducts[0].name").value("Badami Organic Mango"));

        mockMvc.perform(post("/api/consumer/assistant/ask")
                        .with(jwtFor(farmerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "prompt": "Hello" }
                                """))
                .andExpect(status().isForbidden());
    }
}
