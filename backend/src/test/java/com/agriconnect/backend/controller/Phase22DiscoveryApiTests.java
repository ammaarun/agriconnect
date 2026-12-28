package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.entity.UserContextPreference;
import com.agriconnect.backend.entity.Wishlist;
import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.repository.WishlistRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase22DiscoveryApiTests {

    @Autowired
    private MockMvc mockMvc;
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
    private OrderRepository orderRepository;
    @Autowired
    private UserContextPreferenceRepository preferenceRepository;

    private Category fruitsCat;
    private Category vegCat;
    private Category grainsCat;

    private Product organicMango;
    private Product farmTwoMango;
    private Product conventionalTomato;
    private Product descriptionMangoBasket;
    private Product lowBudgetSpinach;
    private Product hiddenPendingApple;

    private User consumerA;
    private User consumerB;
    private User consumerC;
    private FarmerProfile farmerOne;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        farmerOne = createFarmer("p22.farmer1." + suffix + "@test.local", "Green Valley " + suffix,
                ApprovalStatus.APPROVED, AccountStatus.ACTIVE);
        FarmerProfile farmerTwo = createFarmer("p22.farmer2." + suffix + "@test.local", "Konkan Orchard " + suffix,
                ApprovalStatus.APPROVED, AccountStatus.ACTIVE);
        FarmerProfile blockedFarmer = createFarmer("p22.blocked." + suffix + "@test.local", "Blocked Farm " + suffix,
                ApprovalStatus.APPROVED, AccountStatus.BLOCKED);

        fruitsCat = createCategory("P22 Fruits " + suffix, "p22-fruits-" + suffix, true);
        vegCat = createCategory("P22 Vegetables " + suffix, "p22-vegetables-" + suffix, true);
        grainsCat = createCategory("P22 Millets " + suffix, "p22-millets-" + suffix, true);
        Category inactiveCat = createCategory("P22 Hidden " + suffix, "p22-hidden-" + suffix, false);

        organicMango = createProduct(farmerOne, fruitsCat, "P22 Alphonso Mango " + suffix,
                "Sun-ripened Ratnagiri harvest", new BigDecimal("260.00"), new BigDecimal("20.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.APPROVED, true);

        farmTwoMango = createProduct(farmerTwo, fruitsCat, "P22 Kesar Mango " + suffix,
                "Fresh orchard fruit", new BigDecimal("240.00"), new BigDecimal("18.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.APPROVED, true);

        descriptionMangoBasket = createProduct(farmerTwo, grainsCat, "P22 Seasonal Hamper " + suffix,
                "Pairs nicely with mango pulp and grains", new BigDecimal("300.00"), new BigDecimal("12.00"),
                FarmingType.CONVENTIONAL, false, ApprovalStatus.APPROVED, true);

        conventionalTomato = createProduct(farmerOne, vegCat, "P22 Heirloom Tomatoes " + suffix,
                "Vine harvested crisp tomatoes", new BigDecimal("70.00"), new BigDecimal("35.00"),
                FarmingType.CONVENTIONAL, false, ApprovalStatus.APPROVED, true);

        lowBudgetSpinach = createProduct(farmerTwo, vegCat, "P22 Organic Spinach " + suffix,
                "Pesticide-free tender leaves", new BigDecimal("45.00"), new BigDecimal("25.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.APPROVED, true);

        hiddenPendingApple = createProduct(farmerOne, fruitsCat, "P22 Pending Mango " + suffix,
                "Unapproved draft product", new BigDecimal("180.00"), new BigDecimal("10.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.PENDING, true);
        createProduct(blockedFarmer, fruitsCat, "P22 Blocked Mango " + suffix,
                "Should never show publicly", new BigDecimal("150.00"), new BigDecimal("10.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.APPROVED, true);
        createProduct(farmerOne, inactiveCat, "P22 InactiveCat Mango " + suffix,
                "Should never show publicly", new BigDecimal("150.00"), new BigDecimal("10.00"),
                FarmingType.ORGANIC, true, ApprovalStatus.APPROVED, true);

        consumerA = createConsumer("p22.consumera." + suffix + "@test.local", "Consumer Alpha");
        consumerB = createConsumer("p22.consumerb." + suffix + "@test.local", "Consumer Beta");
        consumerC = createConsumer("p22.consumerc." + suffix + "@test.local", "Consumer Gamma");
    }

    @Test
    void smartSearch_supportsMultiTokenFarmingTypeTypoToleranceAndRelevanceSort() throws Exception {
        // Multi-token + farmingType keyword matching
        mockMvc.perform(get("/api/products")
                        .param("search", "organic mango"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(organicMango.getName())))
                .andExpect(jsonPath("$.content[*].name", hasItem(farmTwoMango.getName())))
                .andExpect(jsonPath("$.content[*].name", not(hasItem(conventionalTomato.getName()))))
                .andExpect(jsonPath("$.content[*].name", not(hasItem(hiddenPendingApple.getName()))));

        // Conventional farmingType keyword matching
        mockMvc.perform(get("/api/products")
                        .param("search", "conventional tomatoes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(conventionalTomato.getName())))
                .andExpect(jsonPath("$.content[*].name", not(hasItem(lowBudgetSpinach.getName()))));

        // Bounded typo tolerance recovers close match and rejects unrelated noise
        mockMvc.perform(get("/api/products")
                        .param("search", "alponso manog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(organicMango.getName())));

        mockMvc.perform(get("/api/products")
                        .param("search", "no-such-harvest-xyz-999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Relevance sort ranks name match above description-only match
        String body = mockMvc.perform(get("/api/products")
                        .param("search", "mango")
                        .param("sortBy", "relevance")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(organicMango.getName())))
                .andExpect(jsonPath("$.content[*].name", hasItem(descriptionMangoBasket.getName())))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body.indexOf(organicMango.getName()))
                .isLessThan(body.indexOf(descriptionMangoBasket.getName()));
    }

    @Test
    void fullCatalogSuggestions_returnsProductCategoryAndFuzzyMatches_andRejectsTooLongQuery() throws Exception {
        mockMvc.perform(get("/api/products/suggestions")
                        .param("q", "organic mango")
                        .param("limit", "6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fuzzyMatched").value(false))
                .andExpect(jsonPath("$.products[*].name", hasItem(organicMango.getName())))
                .andExpect(jsonPath("$.products[*].name", not(hasItem(hiddenPendingApple.getName()))));

        // Typo recovery in suggestions
        mockMvc.perform(get("/api/products/suggestions")
                        .param("q", "alponso"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fuzzyMatched").value(true))
                .andExpect(jsonPath("$.products[*].name", hasItem(organicMango.getName())));

        // Empty query returns safe categories without leaking hit counts
        mockMvc.perform(get("/api/products/suggestions")
                        .param("q", "   "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(0))
                .andExpect(jsonPath("$.categories[*].name", hasItem(fruitsCat.getName())));

        // Excessively long query rejected
        mockMvc.perform(get("/api/products/suggestions")
                        .param("q", "a".repeat(121)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void trendingAndPopularitySort_suppressPopularityLabelsBelowThresholdAndActivateWhenThresholdMet() throws Exception {
        // With only 1 consumer signal (< 3 threshold), popularity labels must be suppressed
        addWishlistItem(consumerA, conventionalTomato);

        mockMvc.perform(get("/api/products/trending").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.popularitySignalsActive").value(false))
                .andExpect(jsonPath("$.products[*].badge", not(hasItem("Popular"))))
                .andExpect(jsonPath("$.products[0].badge").value(nullValue()));

        // Popularity sort still works safely without throwing or leaking user info
        mockMvc.perform(get("/api/products").param("sortBy", "popularity").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(organicMango.getName())));

        // Once >= 3 distinct consumers engage with conventionalTomato, popularity activates cleanly without exposing counts
        addWishlistItem(consumerB, conventionalTomato);
        createNonCancelledOrder(consumerC, conventionalTomato);

        String trendingJson = mockMvc.perform(get("/api/products/trending").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.popularitySignalsActive").value(true))
                .andExpect(jsonPath("$.products[*].badge", hasItem("Popular")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(trendingJson).doesNotContain(consumerA.getEmail());
        assertThat(trendingJson).doesNotContain("distinctConsumers");

        // Sort by popularity puts qualified popular product at the top
        mockMvc.perform(get("/api/products").param("sortBy", "popularity").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value(conventionalTomato.getName()));
    }

    @Test
    void relatedProducts_excludesAnchorPrioritizesSameCategoryAndRejectsHiddenAnchors() throws Exception {
        mockMvc.perform(get("/api/products/{id}/related", organicMango.getId())
                        .param("limit", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].product.id", not(hasItem(organicMango.getId().toString()))))
                .andExpect(jsonPath("$[0].product.id").value(farmTwoMango.getId().toString()))
                .andExpect(jsonPath("$[0].reason", containsString("Same category")));

        // Hidden / pending anchor returns 404
        mockMvc.perform(get("/api/products/{id}/related", hiddenPendingApple.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void consumerRecommendations_respectPreferencesHistoryExpiryIsolationAndRbac() throws Exception {
        // Consumer A saves ORGANIC + VALUE + Vegetables preferences and orders from grainsCat
        UserContextPreference prefA = new UserContextPreference();
        prefA.setUser(consumerA);
        prefA.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
        prefA.setFarmingPreference(ContextFarmingPreference.ORGANIC);
        prefA.setBudgetBand(ContextBudgetBand.VALUE);
        prefA.setPreferredCategories(vegCat.getName());
        prefA.setQualityTags("pesticide-free");
        prefA.setExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS));
        preferenceRepository.saveAndFlush(prefA);

        addWishlistItem(consumerA, lowBudgetSpinach);
        createNonCancelledOrder(consumerA, descriptionMangoBasket);

        // Consumer B has expired preference -> must be ignored cleanly and isolated from Consumer A
        UserContextPreference expiredPrefB = new UserContextPreference();
        expiredPrefB.setUser(consumerB);
        expiredPrefB.setContextScope(MekoContextScope.CONSUMER_ASSISTANT);
        expiredPrefB.setFarmingPreference(ContextFarmingPreference.ORGANIC);
        expiredPrefB.setPreferredCategories(vegCat.getName());
        expiredPrefB.setExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));
        preferenceRepository.saveAndFlush(expiredPrefB);

        // Consumer A sees lowBudgetSpinach at rank 0 with non-PII Organic/preference reason
        mockMvc.perform(get("/api/consumer/recommendations")
                        .with(jwtFor(consumerA.getId(), "CONSUMER"))
                        .param("limit", "6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].product.id").value(lowBudgetSpinach.getId().toString()))
                .andExpect(jsonPath("$[0].reason").value("Matches your Organic preference"));

        // Consumer B does NOT inherit Consumer A's wishlist/order/preference reasons
        String consumerBJson = mockMvc.perform(get("/api/consumer/recommendations")
                        .with(jwtFor(consumerB.getId(), "CONSUMER"))
                        .param("limit", "6"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(consumerBJson).doesNotContain("Matches your Organic preference");
        assertThat(consumerBJson).doesNotContain("Inspired by your wishlist");
        assertThat(consumerBJson).doesNotContain("Based on your order history");
        assertThat(consumerBJson).doesNotContain(consumerA.getEmail());

        // Consumer C has no saved UserContextPreference, only a non-cancelled order in grainsCat -> order history drives recommendations
        createNonCancelledOrder(consumerC, descriptionMangoBasket);
        mockMvc.perform(get("/api/consumer/recommendations")
                        .with(jwtFor(consumerC.getId(), "CONSUMER"))
                        .param("limit", "6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].product.categorySlug").value(grainsCat.getSlug()))
                .andExpect(jsonPath("$[0].reason").value("Based on your order history"));

        // Unauthenticated and non-consumer roles blocked
        mockMvc.perform(get("/api/consumer/recommendations")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/consumer/recommendations").with(jwtFor(farmerOne.getUser().getId(), "FARMER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/consumer/recommendations").with(jwtFor(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isForbidden());
    }

    private JwtRequestPostProcessor jwtFor(UUID userId, String role) {
        return jwt()
                .jwt(b -> b.subject(userId.toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private FarmerProfile createFarmer(String email, String farmName,
                                       ApprovalStatus approvalStatus, AccountStatus status) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("hashed");
        u.setFullName("Grower");
        u.setPhone("9876543210");
        u.setRole(Role.FARMER);
        u.setStatus(status);
        u = userRepository.saveAndFlush(u);

        FarmerProfile fp = new FarmerProfile();
        fp.setUser(u);
        fp.setFarmName(farmName);
        fp.setCity("Nashik");
        fp.setDistrict("Nashik");
        fp.setState("Maharashtra");
        fp.setApprovalStatus(approvalStatus);
        return farmerProfileRepository.saveAndFlush(fp);
    }

    private User createConsumer(String email, String fullName) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("hashed");
        u.setFullName(fullName);
        u.setPhone("9123456789");
        u.setRole(Role.CONSUMER);
        u.setStatus(AccountStatus.ACTIVE);
        u = userRepository.saveAndFlush(u);

        ConsumerProfile cp = new ConsumerProfile();
        cp.setUser(u);
        consumerProfileRepository.saveAndFlush(cp);
        return u;
    }

    private Category createCategory(String name, String slug, boolean active) {
        Category c = new Category();
        c.setName(name);
        c.setSlug(slug);
        c.setActive(active);
        return categoryRepository.saveAndFlush(c);
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name, String desc,
                                  BigDecimal price, BigDecimal qty, FarmingType farmingType,
                                  boolean organicVerified, ApprovalStatus approvalStatus, boolean active) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setDescription(desc);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(farmingType);
        p.setOrganicVerified(organicVerified);
        p.setApprovalStatus(approvalStatus);
        p.setActive(active);
        return productRepository.saveAndFlush(p);
    }

    private void addWishlistItem(User consumer, Product product) {
        Wishlist w = wishlistRepository.findByUserId(consumer.getId()).orElseGet(() -> {
            Wishlist created = new Wishlist();
            created.setUser(consumer);
            return wishlistRepository.saveAndFlush(created);
        });
        WishlistItem item = new WishlistItem();
        item.setWishlist(w);
        item.setProduct(product);
        wishlistItemRepository.saveAndFlush(item);
    }

    private void createNonCancelledOrder(User consumer, Product product) {
        Order order = new Order();
        order.setOrderNumber("ORD-P22-" + UUID.randomUUID().toString().substring(0, 8));
        order.setUser(consumer);
        order.setStatus(OrderStatus.COMPLETED);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setSubtotal(product.getPrice());
        order.setDeliveryCharge(BigDecimal.ZERO);
        order.setTotalAmount(product.getPrice());
        order.setShippingName(consumer.getFullName());
        order.setShippingPhone("9123456789");
        order.setShippingAddressLine1("10 Market Road");
        order.setShippingCity("Pune");
        order.setShippingState("Maharashtra");
        order.setShippingPincode("411001");

        FarmerOrder fo = new FarmerOrder();
        fo.setFarmer(product.getFarmer());
        fo.setStatus(FarmerOrderStatus.DELIVERED);
        fo.setSubtotal(product.getPrice());
        fo.setDeliveryCharge(BigDecimal.ZERO);
        fo.setTotalAmount(product.getPrice());

        OrderItem oi = new OrderItem();
        oi.setProduct(product);
        oi.setProductName(product.getName());
        oi.setUnit(product.getUnit());
        oi.setUnitPrice(product.getPrice());
        oi.setQuantity(BigDecimal.ONE);
        oi.setLineTotal(product.getPrice());
        fo.addItem(oi);
        order.addFarmerOrder(fo);

        orderRepository.saveAndFlush(order);
    }
}
