package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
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
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase24ConsumerFeaturesApiTests {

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
    private CartRepository cartRepository;
    @Autowired
    private CartItemRepository cartItemRepository;

    private User consumer;
    private User farmerUser;
    private Category vegCategory;
    private Product cheapVeg;
    private Product priceyVeg;
    private Product outOfStockVeg;
    private Product hiddenVeg;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        consumer = new User();
        consumer.setEmail("p24-cons-" + suffix + "@test.local");
        consumer.setPasswordHash("hashed");
        consumer.setFullName("Phase24 Consumer");
        consumer.setRole(Role.CONSUMER);
        consumer.setStatus(AccountStatus.ACTIVE);
        consumer = userRepository.save(consumer);

        ConsumerProfile cp = new ConsumerProfile();
        cp.setUser(consumer);
        consumerProfileRepository.save(cp);

        farmerUser = new User();
        farmerUser.setEmail("p24-farm-" + suffix + "@test.local");
        farmerUser.setPasswordHash("hashed");
        farmerUser.setFullName("Phase24 Farmer");
        farmerUser.setRole(Role.FARMER);
        farmerUser.setStatus(AccountStatus.ACTIVE);
        farmerUser = userRepository.save(farmerUser);

        FarmerProfile farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Pune Green Acres " + suffix);
        farmer.setCity("Pune");
        farmer.setState("Maharashtra");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.save(farmer);

        vegCategory = new Category();
        vegCategory.setName("P24 Vegetables " + suffix);
        vegCategory.setSlug("p24-vegetables-" + suffix);
        vegCategory.setActive(true);
        vegCategory = categoryRepository.save(vegCategory);

        cheapVeg = createProduct(farmer, vegCategory, "Fresh Okra Basket " + suffix,
                new BigDecimal("95.00"), new BigDecimal("20"), FarmingType.ORGANIC, ApprovalStatus.APPROVED);
        priceyVeg = createProduct(farmer, vegCategory, "Artisan Asparagus Box " + suffix,
                new BigDecimal("360.00"), new BigDecimal("10"), FarmingType.ORGANIC, ApprovalStatus.APPROVED);
        outOfStockVeg = createProduct(farmer, vegCategory, "Seasonal Green Peas " + suffix,
                new BigDecimal("80.00"), BigDecimal.ZERO, FarmingType.CONVENTIONAL, ApprovalStatus.APPROVED);
        hiddenVeg = createProduct(farmer, vegCategory, "Draft Carrot Lot " + suffix,
                new BigDecimal("50.00"), new BigDecimal("10"), FarmingType.CONVENTIONAL, ApprovalStatus.PENDING);
    }

    @Test
    void smartNaturalLanguageAndLocationSearchRespectPriceCeilingAndLocation() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("search", "Fresh vegetables under 150 rupees from Pune")
                        .param("categorySlug", vegCategory.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem(cheapVeg.getName())))
                .andExpect(jsonPath("$.content[*].name", not(hasItem(priceyVeg.getName()))))
                .andExpect(jsonPath("$.content[*].price", everyItem(lessThanOrEqualTo(150.0))));

        mockMvc.perform(get("/api/products")
                        .param("location", "Pune")
                        .param("categorySlug", vegCategory.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].farmerCity", everyItem(containsString("Pune"))));
    }

    @Test
    void alternativesReturnOnlyInStockPublicProductsAndRejectHiddenAnchors() throws Exception {
        mockMvc.perform(get("/api/products/{id}/alternatives", outOfStockVeg.getId())
                        .param("limit", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].product.id", not(hasItem(outOfStockVeg.getId().toString()))))
                .andExpect(jsonPath("$[*].product.id", hasItem(cheapVeg.getId().toString())))
                .andExpect(jsonPath("$[*].product.stockStatus", everyItem(not("OUT_OF_STOCK"))));

        mockMvc.perform(get("/api/products/{id}/alternatives", hiddenVeg.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void productComparisonReturnsStructuredFactsAndValidatesCountAndVisibility() throws Exception {
        mockMvc.perform(get("/api/products/compare")
                        .param("ids", cheapVeg.getId().toString(), priceyVeg.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowestPriceProductId").value(cheapVeg.getId().toString()))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].pricePerUnitLabel").value(containsString("INR 95.00 / KG")))
                .andExpect(jsonPath("$.comparisonNote").value(containsString("zero estimated ratings")));

        mockMvc.perform(get("/api/products/compare"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("ids")));

        mockMvc.perform(get("/api/products/compare")
                        .param("ids", ""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products/compare")
                        .param("ids", cheapVeg.getId().toString()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products/compare")
                        .param("ids",
                                cheapVeg.getId().toString(),
                                priceyVeg.getId().toString(),
                                outOfStockVeg.getId().toString(),
                                UUID.randomUUID().toString(),
                                UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products/compare")
                        .param("ids", "not-a-valid-uuid"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products/compare")
                        .param("ids", cheapVeg.getId().toString(), hiddenVeg.getId().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void smartCartSuggestionsProvideInStockReplacementsAndEnforceConsumerRole() throws Exception {
        Cart cart = new Cart();
        cart.setUser(consumer);
        cart = cartRepository.save(cart);

        CartItem ci = new CartItem();
        ci.setCart(cart);
        ci.setProduct(outOfStockVeg);
        ci.setQuantity(BigDecimal.ONE);
        cartItemRepository.saveAndFlush(ci);

        mockMvc.perform(get("/api/consumer/intelligence/cart-suggestions")
                        .with(jwtFor(consumer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].badge").value("Replacement"))
                .andExpect(jsonPath("$[0].reason").value(containsString(outOfStockVeg.getName())))
                .andExpect(jsonPath("$[*].product.id", not(hasItem(outOfStockVeg.getId().toString()))));

        mockMvc.perform(get("/api/consumer/intelligence/cart-suggestions"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/consumer/intelligence/cart-suggestions")
                        .with(jwtFor(farmerUser)))
                .andExpect(status().isForbidden());
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name,
                                  BigDecimal price, BigDecimal qty, FarmingType farmingType,
                                  ApprovalStatus approvalStatus) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setDescription("Grown in " + farmer.getCity() + " vegetables lot");
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(farmingType);
        p.setOrganicVerified(farmingType == FarmingType.ORGANIC);
        p.setApprovalStatus(approvalStatus);
        p.setActive(true);
        p.setLocation(farmer.getCity());
        return productRepository.save(p);
    }

    private JwtRequestPostProcessor jwtFor(User user) {
        return jwt()
                .jwt(j -> j.subject(user.getId().toString()).claim("role", user.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }
}
