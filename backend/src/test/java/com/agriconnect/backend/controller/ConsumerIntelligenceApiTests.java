package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.OrderRepository;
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
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ConsumerIntelligenceApiTests {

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
    private OrderRepository orderRepository;

    private User consumerA;
    private User consumerB;
    private User farmerUser;
    private Category vegCategory;
    private Category grainCategory;
    private Product tomatoes;
    private Product rice;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        consumerA = createUser("cons-a-" + suffix + "@test.local", "Consumer Alpha", Role.CONSUMER);
        consumerB = createUser("cons-b-" + suffix + "@test.local", "Consumer Beta", Role.CONSUMER);
        farmerUser = createUser("farmer-" + suffix + "@test.local", "Farmer Fresh", Role.FARMER);

        FarmerProfile farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Green Valley Farm " + suffix);
        farmer.setFarmDescription("Direct farm produce");
        farmer.setCity("Bengaluru");
        farmer.setState("Karnataka");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.save(farmer);

        vegCategory = createCategory("Phase24 Vegetables " + suffix, "phase24-veg-" + suffix);
        grainCategory = createCategory("Phase24 Grains " + suffix, "phase24-grain-" + suffix);

        tomatoes = createProduct(farmer, vegCategory, "Heirloom Tomatoes " + suffix, new BigDecimal("65.00"), new BigDecimal("25"));
        rice = createProduct(farmer, grainCategory, "Red Matta Rice " + suffix, new BigDecimal("110.00"), new BigDecimal("15"));

        placeOrder(consumerA, farmer, tomatoes, new BigDecimal("2"), new BigDecimal("130.00"), OrderStatus.COMPLETED, FarmerOrderStatus.DELIVERED);
        placeOrder(consumerB, farmer, rice, new BigDecimal("3"), new BigDecimal("330.00"), OrderStatus.COMPLETED, FarmerOrderStatus.DELIVERED);
    }

    @Test
    void consumerOverviewReturnsOnlyOwnShoppingIntelligenceAndEmptyStateForNewConsumer() throws Exception {
        mockMvc.perform(get("/api/consumer/intelligence/overview")
                        .with(jwtFor(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasShoppingHistory").value(true))
                .andExpect(jsonPath("$.totalOrders").value(1))
                .andExpect(jsonPath("$.frequentCategories[0].categoryName").value(vegCategory.getName()))
                .andExpect(jsonPath("$.frequentCategories[*].categoryName", not(hasItem(grainCategory.getName()))))
                .andExpect(jsonPath("$.frequentProducts[0].productName").value(tomatoes.getName()))
                .andExpect(jsonPath("$.frequentProducts[0].availableNow").value(true))
                .andExpect(jsonPath("$.frequentProducts[*].productName", not(hasItem(rice.getName()))))
                .andExpect(jsonPath("$.activitySummary").value(containsString("top category: " + vegCategory.getName())));

        User freshConsumer = createUser("cons-new-" + UUID.randomUUID().toString().substring(0, 6) + "@test.local", "New Consumer", Role.CONSUMER);
        mockMvc.perform(get("/api/consumer/intelligence/overview")
                        .with(jwtFor(freshConsumer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasShoppingHistory").value(false))
                .andExpect(jsonPath("$.totalOrders").value(0))
                .andExpect(jsonPath("$.frequentCategories").isEmpty())
                .andExpect(jsonPath("$.frequentProducts").isEmpty())
                .andExpect(jsonPath("$.emptyStateMessage").isNotEmpty());
    }

    @Test
    void consumerOverviewRejectsUnauthenticatedAndFarmerAccess() throws Exception {
        mockMvc.perform(get("/api/consumer/intelligence/overview"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/consumer/intelligence/overview")
                        .with(jwtFor(farmerUser)))
                .andExpect(status().isForbidden());
    }

    private User createUser(String email, String fullName, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed");
        user.setFullName(fullName);
        user.setRole(role);
        user.setStatus(AccountStatus.ACTIVE);
        user = userRepository.save(user);
        if (role == Role.CONSUMER) {
            ConsumerProfile profile = new ConsumerProfile();
            profile.setUser(user);
            consumerProfileRepository.save(profile);
        }
        return user;
    }

    private Category createCategory(String name, String slug) {
        Category cat = new Category();
        cat.setName(name);
        cat.setSlug(slug);
        cat.setActive(true);
        return categoryRepository.save(cat);
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name, BigDecimal price, BigDecimal qty) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setDescription("Fresh " + name + " grown locally");
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(FarmingType.ORGANIC);
        p.setOrganicVerified(true);
        p.setApprovalStatus(ApprovalStatus.APPROVED);
        p.setActive(true);
        p.setLocation("Bengaluru");
        return productRepository.save(p);
    }

    private void placeOrder(User buyer, FarmerProfile farmer, Product product, BigDecimal qty, BigDecimal total,
                            OrderStatus orderStatus, FarmerOrderStatus farmerOrderStatus) {
        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8));
        order.setUser(buyer);
        order.setStatus(orderStatus);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setSubtotal(total);
        order.setDeliveryCharge(BigDecimal.ZERO);
        order.setTotalAmount(total);
        order.setShippingName("Test Recipient");
        order.setShippingPhone("9999999999");
        order.setShippingAddressLine1("10 Market Rd");
        order.setShippingCity("Bengaluru");
        order.setShippingState("Karnataka");
        order.setShippingPincode("560001");

        FarmerOrder fo = new FarmerOrder();
        fo.setFarmer(farmer);
        fo.setStatus(farmerOrderStatus);
        fo.setSubtotal(total);
        fo.setDeliveryCharge(BigDecimal.ZERO);
        fo.setTotalAmount(total);

        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setProductName(product.getName());
        item.setUnit(product.getUnit());
        item.setUnitPrice(product.getPrice());
        item.setQuantity(qty);
        item.setLineTotal(total);

        fo.addItem(item);
        order.addFarmerOrder(fo);
        orderRepository.saveAndFlush(order);
    }

    private JwtRequestPostProcessor jwtFor(User user) {
        return jwt()
                .jwt(j -> j.subject(user.getId().toString()).claim("role", user.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }
}
