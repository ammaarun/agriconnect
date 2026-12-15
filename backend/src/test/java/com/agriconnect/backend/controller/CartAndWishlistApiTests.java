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
import com.agriconnect.backend.repository.CartItemRepository;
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
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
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
class CartAndWishlistApiTests {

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
    private CartItemRepository cartItemRepository;

    private User consumerA;
    private User consumerB;
    private Product tomato;
    private Product potato;
    private Product pendingProduct;

    @BeforeEach
    void setUp() {
        consumerA = createConsumer("phase10.consumera@test.local", "Consumer A");
        consumerB = createConsumer("phase10.consumerb@test.local", "Consumer B");

        User farmerUser = new User();
        farmerUser.setEmail("phase10.farmer@test.local");
        farmerUser.setPasswordHash("hashed-placeholder");
        farmerUser.setFullName("Phase10 Farmer");
        farmerUser.setPhone("9876543210");
        farmerUser.setRole(Role.FARMER);
        farmerUser = userRepository.saveAndFlush(farmerUser);

        FarmerProfile farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Phase10 Farm");
        farmer.setCity("Nashik");
        farmer.setState("Maharashtra");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.saveAndFlush(farmer);

        Category veg = new Category();
        veg.setName("Phase10 Veg");
        veg.setSlug("phase10-veg");
        veg.setActive(true);
        veg = categoryRepository.saveAndFlush(veg);

        tomato = createProduct(farmer, veg, "Fresh Tomatoes", new BigDecimal("40.00"),
                new BigDecimal("10.00"), ApprovalStatus.APPROVED);
        potato = createProduct(farmer, veg, "Organic Potatoes", new BigDecimal("30.00"),
                new BigDecimal("15.00"), ApprovalStatus.APPROVED);
        pendingProduct = createProduct(farmer, veg, "Pending Spinach", new BigDecimal("20.00"),
                new BigDecimal("5.00"), ApprovalStatus.PENDING);
    }

    @Test
    void cartFlow_mergesDuplicatesComputesLivePricesAndValidatesStock() throws Exception {
        // Add 2 kg tomato -> 2 * 40 = 80
        mockMvc.perform(post("/api/consumer/cart/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + tomato.getId() + "\",\"quantity\":2.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(2.00))
                .andExpect(jsonPath("$.items[0].lineTotal").value(80.00))
                .andExpect(jsonPath("$.subtotal").value(80.00));

        // Add 3 kg tomato again -> merges to 5 kg (no duplicate row)
        mockMvc.perform(post("/api/consumer/cart/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + tomato.getId() + "\",\"quantity\":3.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(5.00))
                .andExpect(jsonPath("$.subtotal").value(200.00));

        assertThat(cartItemRepository.findAll().stream()
                .filter(i -> i.getProduct().getId().equals(tomato.getId()))
                .count()).isEqualTo(1);

        // Exceeding stock (5 + 6 = 11 > 10) fails
        mockMvc.perform(post("/api/consumer/cart/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + tomato.getId() + "\",\"quantity\":6.00}"))
                .andExpect(status().isBadRequest());

        // Live price update reflects immediately in GET /api/consumer/cart (no stored cart prices)
        tomato.setPrice(new BigDecimal("50.00"));
        productRepository.saveAndFlush(tomato);

        mockMvc.perform(get("/api/consumer/cart").with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(50.00))
                .andExpect(jsonPath("$.items[0].lineTotal").value(250.00))
                .andExpect(jsonPath("$.subtotal").value(250.00));

        // Update quantity via PUT
        mockMvc.perform(put("/api/consumer/cart/items/{productId}", tomato.getId())
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(200.00));

        // Add second product then remove tomato
        mockMvc.perform(post("/api/consumer/cart/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + potato.getId() + "\",\"quantity\":2.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.subtotal").value(260.00));

        mockMvc.perform(delete("/api/consumer/cart/items/{productId}", tomato.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(1))
                .andExpect(jsonPath("$.subtotal").value(60.00));

        // Consumer B's cart is completely isolated and empty
        mockMvc.perform(get("/api/consumer/cart").with(consumerJwt(consumerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(0));

        // Clear Consumer A's cart
        mockMvc.perform(delete("/api/consumer/cart").with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(0))
                .andExpect(jsonPath("$.subtotal").value(0.00));
    }

    @Test
    void wishlistFlow_preventsDuplicatesAndBlocksUnapprovedProducts() throws Exception {
        // Unapproved product rejected for cart & wishlist
        mockMvc.perform(post("/api/consumer/cart/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + pendingProduct.getId() + "\",\"quantity\":1.00}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/consumer/wishlist/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + pendingProduct.getId() + "\"}"))
                .andExpect(status().isConflict());

        // Add to wishlist
        mockMvc.perform(post("/api/consumer/wishlist/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + tomato.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(1))
                .andExpect(jsonPath("$.items[0].productName").value("Fresh Tomatoes"));

        // Duplicate wishlist entry returns 409 Conflict
        mockMvc.perform(post("/api/consumer/wishlist/items")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + tomato.getId() + "\"}"))
                .andExpect(status().isConflict());

        // Remove from wishlist
        mockMvc.perform(delete("/api/consumer/wishlist/items/{productId}", tomato.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(0));

        // Removing missing wishlist item returns 404
        mockMvc.perform(delete("/api/consumer/wishlist/items/{productId}", tomato.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "FARMER")
    void cartAndWishlist_asFarmer_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/consumer/cart")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/consumer/wishlist")).andExpect(status().isForbidden());
    }

    @Test
    void cartAndWishlist_unauthenticated_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/consumer/cart")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/consumer/wishlist")).andExpect(status().isUnauthorized());
    }

    private JwtRequestPostProcessor consumerJwt(User user) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CONSUMER"));
    }

    private User createConsumer(String email, String fullName) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName(fullName);
        user.setPhone("9876543210");
        user.setRole(Role.CONSUMER);
        user = userRepository.saveAndFlush(user);

        ConsumerProfile profile = new ConsumerProfile();
        profile.setUser(user);
        consumerProfileRepository.saveAndFlush(profile);
        return user;
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name,
                                  BigDecimal price, BigDecimal qty, ApprovalStatus status) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(FarmingType.ORGANIC);
        p.setApprovalStatus(status);
        p.setActive(true);
        return productRepository.saveAndFlush(p);
    }
}
