package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderApiTests {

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

    @Autowired
    private FarmerOrderRepository farmerOrderRepository;

    @Autowired
    private InventoryTransactionRepository inventoryTransactionRepository;

    private User consumerA;
    private User consumerB;
    private FarmerProfile mhFarmer;
    private FarmerProfile kaFarmer;
    private Product tomato;
    private Product pepper;
    private Address mhAddress;

    @BeforeEach
    void setUp() {
        consumerA = createConsumer("phase12.consumera@test.local", "Asha Consumer");
        consumerB = createConsumer("phase12.consumerb@test.local", "Ravi Consumer");

        mhFarmer = createFarmer("phase12.mh@test.local", "Pune Farm", "Maharashtra");
        kaFarmer = createFarmer("phase12.ka@test.local", "Coorg Spice Farm", "Karnataka");

        Category cat = new Category();
        cat.setName("Phase12 Category");
        cat.setSlug("phase12-category");
        cat.setActive(true);
        cat = categoryRepository.saveAndFlush(cat);

        tomato = createProduct(mhFarmer, cat, "Heirloom Tomato", new BigDecimal("60.00"), new BigDecimal("10.00"));
        pepper = createProduct(kaFarmer, cat, "Black Pepper", new BigDecimal("300.00"), new BigDecimal("5.00"));

        mhAddress = new Address();
        mhAddress.setUser(consumerA);
        mhAddress.setRecipientName("Asha Consumer");
        mhAddress.setPhone("9876543210");
        mhAddress.setAddressLine1("22 JM Road");
        mhAddress.setCity("Pune");
        mhAddress.setState("Maharashtra");
        mhAddress.setPincode("411004");
        mhAddress.setDefaultAddress(true);
        mhAddress = addressRepository.saveAndFlush(mhAddress);
    }

    @Test
    void placeOrder_splitsByFarmerDecrementsStockRecordsLedgerAndSupportsIdempotency() throws Exception {
        Cart cart = createCartWithItems(consumerA, tomato, new BigDecimal("3.00"), pepper, new BigDecimal("1.00"));

        String requestBody = "{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"COD\"}";

        // Missing Idempotency-Key rejected
        mockMvc.perform(post("/api/consumer/orders")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());

        // Place order -> tomato: 3*60=180 (+40 delivery=220), pepper: 1*300=300 (+80 delivery=380)
        // Grand: subtotal=480, delivery=120, total=600
        mockMvc.perform(post("/api/consumer/orders")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "place-order-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.subtotal").value(480.00))
                .andExpect(jsonPath("$.deliveryCharge").value(120.00))
                .andExpect(jsonPath("$.totalAmount").value(600.00))
                .andExpect(jsonPath("$.farmerOrders.length()").value(2))
                .andExpect(jsonPath("$.farmerOrders[0].statusHistory[0].status").value("PLACED"));

        // Stock decremented and cart cleared
        Product reloadedTomato = productRepository.findById(tomato.getId()).orElseThrow();
        Product reloadedPepper = productRepository.findById(pepper.getId()).orElseThrow();
        assertThat(reloadedTomato.getAvailableQuantity()).isEqualByComparingTo("7.00");
        assertThat(reloadedPepper.getAvailableQuantity()).isEqualByComparingTo("4.00");
        assertThat(cartItemRepository.findByCartIdOrderByCreatedAtAsc(cart.getId())).isEmpty();

        // SALE ledger entries created
        List<InventoryTransaction> tomatoTx = inventoryTransactionRepository
                .findByProductIdOrderByCreatedAtDesc(tomato.getId(), PageRequest.of(0, 10))
                .getContent();
        assertThat(tomatoTx).hasSize(1);
        assertThat(tomatoTx.getFirst().getType()).isEqualTo(InventoryTransactionType.SALE);
        assertThat(tomatoTx.getFirst().getQuantityChange()).isEqualByComparingTo("-3.00");
        assertThat(tomatoTx.getFirst().getQuantityAfter()).isEqualByComparingTo("7.00");

        // Idempotent replay returns 200 OK with the same order and does NOT decrement stock again
        mockMvc.perform(post("/api/consumer/orders")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "place-order-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(600.00));

        assertThat(productRepository.findById(tomato.getId()).orElseThrow().getAvailableQuantity())
                .isEqualByComparingTo("7.00");

        // Consumer lists & gets own order; Consumer B is forbidden
        Order createdOrder = orderRepository.findByUserIdAndIdempotencyKey(consumerA.getId(), "place-order-key-001")
                .orElseThrow();
        mockMvc.perform(get("/api/consumer/orders").with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].shipmentCount").value(2));

        mockMvc.perform(get("/api/consumer/orders/{id}", createdOrder.getId()).with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(createdOrder.getOrderNumber()));

        mockMvc.perform(get("/api/consumer/orders/{id}", createdOrder.getId()).with(consumerJwt(consumerB)))
                .andExpect(status().isForbidden());
    }

    @Test
    void placeOrder_oversellingPreventedAndRolledBack() throws Exception {
        createCartWithItems(consumerA, pepper, new BigDecimal("6.00"), null, null);

        mockMvc.perform(post("/api/consumer/orders")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "oversell-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"ONLINE\"}"))
                .andExpect(status().isConflict());

        assertThat(productRepository.findById(pepper.getId()).orElseThrow().getAvailableQuantity())
                .isEqualByComparingTo("5.00");
        assertThat(orderRepository.findByUserIdAndIdempotencyKey(consumerA.getId(), "oversell-key-001"))
                .isEmpty();
    }

    @Test
    void farmerOrderManagement_progressesStatusRejectsWithStockRestoreAndSyncsParentOrder() throws Exception {
        createCartWithItems(consumerA, tomato, new BigDecimal("2.00"), pepper, new BigDecimal("1.00"));
        mockMvc.perform(post("/api/consumer/orders")
                        .with(consumerJwt(consumerA))
                        .header("Idempotency-Key", "farmer-mgmt-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + mhAddress.getId() + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated());

        Order order = orderRepository.findByUserIdAndIdempotencyKey(consumerA.getId(), "farmer-mgmt-key-001")
                .orElseThrow();
        List<FarmerOrder> subOrders = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        FarmerOrder mhSubOrder = subOrders.stream()
                .filter(fo -> fo.getFarmer().getId().equals(mhFarmer.getId()))
                .findFirst()
                .orElseThrow();
        FarmerOrder kaSubOrder = subOrders.stream()
                .filter(fo -> fo.getFarmer().getId().equals(kaFarmer.getId()))
                .findFirst()
                .orElseThrow();

        // Farmer cannot access another farmer's sub-order
        mockMvc.perform(get("/api/farmer/orders/{id}", mhSubOrder.getId()).with(farmerJwt(kaFarmer)))
                .andExpect(status().isForbidden());

        // Invalid transition PLACED -> DELIVERED fails
        mockMvc.perform(patch("/api/farmer/orders/{id}/status", mhSubOrder.getId())
                        .with(farmerJwt(mhFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isConflict());

        // Valid progression on MH sub-order: PLACED -> CONFIRMED -> PACKED -> SHIPPED -> DELIVERED
        for (String nextStatus : List.of("CONFIRMED", "PACKED", "SHIPPED", "DELIVERED")) {
            mockMvc.perform(patch("/api/farmer/orders/{id}/status", mhSubOrder.getId())
                            .with(farmerJwt(mhFarmer))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + nextStatus + "\",\"note\":\"Step " + nextStatus + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(nextStatus));
        }

        // Farmer KA rejects sub-order -> requires note, restores pepper stock to 5.00, records CANCELLATION_RESTORE
        mockMvc.perform(patch("/api/farmer/orders/{id}/status", kaSubOrder.getId())
                        .with(farmerJwt(kaFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/farmer/orders/{id}/status", kaSubOrder.getId())
                        .with(farmerJwt(kaFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\",\"note\":\"Out of seasonal batch\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.statusReason").value("Out of seasonal batch"));

        assertThat(productRepository.findById(pepper.getId()).orElseThrow().getAvailableQuantity())
                .isEqualByComparingTo("5.00");

        List<InventoryTransaction> pepperTx = inventoryTransactionRepository
                .findByProductIdOrderByCreatedAtDesc(pepper.getId(), PageRequest.of(0, 10))
                .getContent();
        assertThat(pepperTx.getFirst().getType()).isEqualTo(InventoryTransactionType.CANCELLATION_RESTORE);
        assertThat(pepperTx.getFirst().getQuantityChange()).isEqualByComparingTo("1.00");

        // Verify farmer order listing and full history
        mockMvc.perform(get("/api/farmer/orders").with(farmerJwt(mhFarmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].statusHistory.length()").value(5));

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PLACED);
    }

    private JwtRequestPostProcessor consumerJwt(User user) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CONSUMER"));
    }

    private JwtRequestPostProcessor farmerJwt(FarmerProfile farmer) {
        return jwt()
                .jwt(builder -> builder.subject(farmer.getUser().getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_FARMER"));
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
        user.setFullName("Farmer " + farmName);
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

    private Product createProduct(FarmerProfile farmer, Category cat, String name, BigDecimal price, BigDecimal qty) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(cat);
        p.setName(name);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(FarmingType.ORGANIC);
        p.setApprovalStatus(ApprovalStatus.APPROVED);
        p.setActive(true);
        return productRepository.saveAndFlush(p);
    }

    private Cart createCartWithItems(User user, Product p1, BigDecimal q1, Product p2, BigDecimal q2) {
        Cart cart = new Cart();
        cart.setUser(user);
        cart = cartRepository.saveAndFlush(cart);

        CartItem item1 = new CartItem();
        item1.setCart(cart);
        item1.setProduct(p1);
        item1.setQuantity(q1);
        cartItemRepository.saveAndFlush(item1);

        if (p2 != null && q2 != null) {
            CartItem item2 = new CartItem();
            item2.setCart(cart);
            item2.setProduct(p2);
            item2.setQuantity(q2);
            cartItemRepository.saveAndFlush(item2);
        }
        return cart;
    }
}
