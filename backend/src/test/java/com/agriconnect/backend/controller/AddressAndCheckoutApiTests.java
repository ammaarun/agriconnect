package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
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
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AddressAndCheckoutApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ConsumerProfileRepository consumerProfileRepository;

    @Autowired
    private FarmerProfileRepository farmerProfileRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    private User consumerA;
    private User consumerB;
    private Product sameStateProduct;
    private Product interStateProduct;

    @BeforeEach
    void setUp() {
        consumerA = createConsumer("phase11.consumera@test.local", "Consumer A");
        consumerB = createConsumer("phase11.consumerb@test.local", "Consumer B");

        FarmerProfile mhFarmer = createFarmer("phase11.mh@test.local", "Pune Organic", "Maharashtra");
        FarmerProfile kaFarmer = createFarmer("phase11.ka@test.local", "Coorg Spices", "Karnataka");

        Category cat = new Category();
        cat.setName("Phase11 Produce");
        cat.setSlug("phase11-produce");
        cat.setActive(true);
        cat = categoryRepository.saveAndFlush(cat);

        sameStateProduct = createProduct(mhFarmer, cat, "Pune Strawberries", new BigDecimal("200.00"));
        interStateProduct = createProduct(kaFarmer, cat, "Coorg Pepper", new BigDecimal("300.00"));
    }

    @Test
    void addresses_crudDefaultSwitchingOwnershipAndValidation() throws Exception {
        String homeBody = """
                {
                  "label": "Home",
                  "recipientName": "Asha Patil",
                  "phone": "9876543210",
                  "addressLine1": "12 MG Road",
                  "city": "Pune",
                  "state": "Maharashtra",
                  "pincode": "411001",
                  "defaultAddress": false
                }
                """;

        // First address automatically becomes default
        mockMvc.perform(post("/api/consumer/addresses")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(homeBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultAddress").value(true))
                .andExpect(jsonPath("$.serviceable").value(true));

        String workBody = """
                {
                  "label": "Work",
                  "recipientName": "Asha Patil",
                  "phone": "9876543210",
                  "addressLine1": "99 Tech Park",
                  "city": "Pune",
                  "state": "Maharashtra",
                  "pincode": "411057",
                  "defaultAddress": true
                }
                """;

        // Second address with defaultAddress=true switches default cleanly
        mockMvc.perform(post("/api/consumer/addresses")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(workBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultAddress").value(true));

        List<Address> addresses = addressRepository
                .findByUserIdOrderByDefaultAddressDescCreatedAtDesc(consumerA.getId());
        assertThat(addresses).hasSize(2);
        Address work = addresses.get(0);
        Address home = addresses.get(1);
        assertThat(work.isDefaultAddress()).isTrue();
        assertThat(home.isDefaultAddress()).isFalse();

        // Cross-consumer ownership check
        mockMvc.perform(get("/api/consumer/addresses/{id}", home.getId())
                        .with(consumerJwt(consumerB)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/consumer/addresses/{id}", home.getId())
                        .with(consumerJwt(consumerB)))
                .andExpect(status().isForbidden());

        // Set home back to default via PATCH
        mockMvc.perform(patch("/api/consumer/addresses/{id}/default", home.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultAddress").value(true));

        // Update home
        mockMvc.perform(put("/api/consumer/addresses/{id}", home.getId())
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(homeBody.replace("12 MG Road", "15 FC Road")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addressLine1").value("15 FC Road"));

        // Delete current default -> remaining address is promoted to default
        mockMvc.perform(delete("/api/consumer/addresses/{id}", home.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isNoContent());

        List<Address> remaining = addressRepository
                .findByUserIdOrderByDefaultAddressDescCreatedAtDesc(consumerA.getId());
        assertThat(remaining).hasSize(1);
        assertThat(remaining.getFirst().isDefaultAddress()).isTrue();
    }

    @Test
    void checkoutPreview_calculatesServerSideDeliveryChargesServiceabilityAndIdempotency() throws Exception {
        Address mhAddress = saveAddress(consumerA, "Maharashtra", "411001", true);
        Address unserviceableAddress = saveAddress(consumerA, "Maharashtra", "900001", false);
        Address otherConsumerAddress = saveAddress(consumerB, "Maharashtra", "411001", true);

        Cart cart = new Cart();
        cart.setUser(consumerA);
        cart = cartRepository.saveAndFlush(cart);
        addCartItem(cart, sameStateProduct, new BigDecimal("1.00"));  // 200 (< 500, same state -> 40)
        addCartItem(cart, interStateProduct, new BigDecimal("1.00")); // 300 (< 500, inter state -> 80)

        // Unserviceable pincode rejected
        mockMvc.perform(post("/api/consumer/checkout/preview")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + unserviceableAddress.getId() + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Delivery is currently not available for pincode 900001"));

        // Other consumer's address forbidden
        mockMvc.perform(post("/api/consumer/checkout/preview")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + otherConsumerAddress.getId() + "\",\"paymentMethod\":\"ONLINE\"}"))
                .andExpect(status().isForbidden());

        // Invalid short idempotency key rejected
        mockMvc.perform(post("/api/consumer/checkout/preview")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"ONLINE\"}"))
                .andExpect(status().isBadRequest());

        // Valid multi-farmer preview: subtotal = 500.00, delivery = 40 + 80 = 120.00, total = 620.00
        mockMvc.perform(post("/api/consumer/checkout/preview")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "order-key-12345")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"ONLINE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.farmerShipments.length()").value(2))
                .andExpect(jsonPath("$.subtotal").value(500.00))
                .andExpect(jsonPath("$.deliveryCharge").value(120.00))
                .andExpect(jsonPath("$.totalAmount").value(620.00))
                .andExpect(jsonPath("$.suggestedIdempotencyKey").value("order-key-12345"));

        // Duplicate idempotency key already present on an order returns 409 Conflict
        Order existingOrder = new Order();
        existingOrder.setOrderNumber("ORD-TEST-001");
        existingOrder.setUser(consumerA);
        existingOrder.setStatus(OrderStatus.PLACED);
        existingOrder.setPaymentMethod(PaymentMethod.COD);
        existingOrder.setSubtotal(new BigDecimal("200.00"));
        existingOrder.setDeliveryCharge(new BigDecimal("40.00"));
        existingOrder.setTotalAmount(new BigDecimal("240.00"));
        existingOrder.setShippingName("Asha");
        existingOrder.setShippingPhone("9876543210");
        existingOrder.setShippingAddressLine1("12 MG Road");
        existingOrder.setShippingCity("Pune");
        existingOrder.setShippingState("Maharashtra");
        existingOrder.setShippingPincode("411001");
        existingOrder.setIdempotencyKey("order-key-12345");
        orderRepository.saveAndFlush(existingOrder);

        mockMvc.perform(post("/api/consumer/checkout/preview")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "order-key-12345")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isConflict());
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

    private FarmerProfile createFarmer(String email, String farmName, String state) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName("Phase11 Farmer");
        user.setPhone("9876543210");
        user.setRole(Role.FARMER);
        user = userRepository.saveAndFlush(user);

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(farmName);
        profile.setCity("City");
        profile.setState(state);
        profile.setApprovalStatus(ApprovalStatus.APPROVED);
        return farmerProfileRepository.saveAndFlush(profile);
    }

    private Product createProduct(FarmerProfile farmer, Category cat, String name, BigDecimal price) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(cat);
        p.setName(name);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(new BigDecimal("20.00"));
        p.setFarmingType(FarmingType.ORGANIC);
        p.setApprovalStatus(ApprovalStatus.APPROVED);
        p.setActive(true);
        return productRepository.saveAndFlush(p);
    }

    private Address saveAddress(User user, String state, String pincode, boolean isDefault) {
        Address a = new Address();
        a.setUser(user);
        a.setRecipientName("Asha");
        a.setPhone("9876543210");
        a.setAddressLine1("12 MG Road");
        a.setCity("Pune");
        a.setState(state);
        a.setPincode(pincode);
        a.setDefaultAddress(isDefault);
        return addressRepository.saveAndFlush(a);
    }

    private void addCartItem(Cart cart, Product product, BigDecimal qty) {
        CartItem item = new CartItem();
        item.setCart(cart);
        item.setProduct(product);
        item.setQuantity(qty);
        cartItemRepository.saveAndFlush(item);
    }
}
