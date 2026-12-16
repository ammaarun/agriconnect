package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.Notification;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.NotificationRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.RazorpayGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TrackingAndNotificationsApiTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RazorpayGateway razorpayGateway;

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
    private PaymentRepository paymentRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private InventoryTransactionRepository inventoryTransactionRepository;

    private User consumerA;
    private User consumerB;
    private FarmerProfile farmer;
    private Product product;
    private Address address;

    @BeforeEach
    void setUp() {
        consumerA = createConsumer("phase14.consumera@test.local", "Asha");
        consumerB = createConsumer("phase14.consumerb@test.local", "Ravi");
        farmer = createFarmer("phase14.farmer@test.local", "Konkan Orchards");

        Category cat = new Category();
        cat.setName("Phase14 Fruits");
        cat.setSlug("phase14-fruits");
        cat.setActive(true);
        cat = categoryRepository.saveAndFlush(cat);

        product = new Product();
        product.setFarmer(farmer);
        product.setCategory(cat);
        product.setName("Cashew Nuts");
        product.setPrice(new BigDecimal("600.00"));
        product.setUnit(MeasurementUnit.KG);
        product.setAvailableQuantity(new BigDecimal("10.00"));
        product.setFarmingType(FarmingType.ORGANIC);
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        product.setActive(true);
        product = productRepository.saveAndFlush(product);

        address = new Address();
        address.setUser(consumerA);
        address.setRecipientName("Asha");
        address.setPhone("9876543210");
        address.setAddressLine1("10 Marine Drive");
        address.setCity("Mumbai");
        address.setState("Maharashtra");
        address.setPincode("400001");
        address.setDefaultAddress(true);
        address = addressRepository.saveAndFlush(address);

        Cart cart = new Cart();
        cart.setUser(consumerA);
        cart = cartRepository.saveAndFlush(cart);
        CartItem item = new CartItem();
        item.setCart(cart);
        item.setProduct(product);
        item.setQuantity(new BigDecimal("2.00"));
        cartItemRepository.saveAndFlush(item);

        when(razorpayGateway.createRefund(eq("pay_p14_ok"), any(), any()))
                .thenReturn("rfnd_p14_001");
    }

    @Test
    void trackingNotificationsCancelAndRefund_fullLifecycleWorks() throws Exception {
        // 1. Place order -> stock drops from 10 to 8, notifications created for consumer and farmer
        mockMvc.perform(post("/api/consumer/orders")
                        .with(userJwt(consumerA, "ROLE_CONSUMER"))
                        .header("Idempotency-Key", "p14-track-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + address.getId() + "\",\"paymentMethod\":\"ONLINE\"}"))
                .andExpect(status().isCreated());

        Order order = orderRepository.findByUserIdAndIdempotencyKey(consumerA.getId(), "p14-track-key-001")
                .orElseThrow();
        FarmerOrder fo = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId()).getFirst();

        // Mark payment SUCCESS so cancellation triggers automatic refund
        Payment paid = new Payment();
        paid.setOrder(order);
        paid.setAmount(order.getTotalAmount());
        paid.setCurrency("INR");
        paid.setStatus(PaymentStatus.SUCCESS);
        paid.setRazorpayOrderId("order_p14_ok");
        paid.setRazorpayPaymentId("pay_p14_ok");
        paymentRepository.saveAndFlush(paid);

        // 2. Farmer confirms shipment -> consumer notified
        mockMvc.perform(patch("/api/farmer/orders/{id}/status", fo.getId())
                        .with(userJwt(farmer.getUser(), "ROLE_FARMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\",\"note\":\"Harvest packed\"}"))
                .andExpect(status().isOk());

        // 3. Track order -> returns timeline with PLACED & CONFIRMED
        mockMvc.perform(get("/api/consumer/orders/{id}/tracking", order.getId())
                        .with(userJwt(consumerA, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(order.getOrderNumber()))
                .andExpect(jsonPath("$.shipments[0].currentStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.shipments[0].timeline.length()").value(2));

        // Cross-consumer tracking forbidden
        mockMvc.perform(get("/api/consumer/orders/{id}/tracking", order.getId())
                        .with(userJwt(consumerB, "ROLE_CONSUMER")))
                .andExpect(status().isForbidden());

        // 4. Cancel order -> restores stock to 10, triggers refund, notifies consumer & farmer
        mockMvc.perform(post("/api/consumer/orders/{id}/cancel", order.getId())
                        .with(userJwt(consumerA, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Changed delivery plans\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("CANCELLED"))
                .andExpect(jsonPath("$.order.farmerOrders[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.refund.status").value("PROCESSED"))
                .andExpect(jsonPath("$.refund.razorpayRefundId").value("rfnd_p14_001"))
                .andExpect(jsonPath("$.refund.amount").value(1200.00));

        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity())
                .isEqualByComparingTo("10.00");

        List<InventoryTransaction> ledger = inventoryTransactionRepository
                .findByProductIdOrderByCreatedAtDesc(product.getId(), PageRequest.of(0, 10))
                .getContent();
        assertThat(ledger.getFirst().getType()).isEqualTo(InventoryTransactionType.CANCELLATION_RESTORE);
        assertThat(ledger.getFirst().getQuantityChange()).isEqualByComparingTo("2.00");

        // Double cancellation blocked
        mockMvc.perform(post("/api/consumer/orders/{id}/cancel", order.getId())
                        .with(userJwt(consumerA, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Again\"}"))
                .andExpect(status().isConflict());

        // 5. Notifications API: unread count, single mark read, cross-user 403, mark all read
        mockMvc.perform(get("/api/notifications/unread-count")
                        .with(userJwt(consumerA, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3)); // placed, confirmed, cancelled

        List<Notification> consumerNotifications = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(consumerA.getId(), PageRequest.of(0, 10))
                .getContent();
        Notification firstNotif = consumerNotifications.getFirst();

        // Another user cannot mark consumerA's notification read
        mockMvc.perform(patch("/api/notifications/{id}/read", firstNotif.getId())
                        .with(userJwt(consumerB, "ROLE_CONSUMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/{id}/read", firstNotif.getId())
                        .with(userJwt(consumerA, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(patch("/api/notifications/read-all")
                        .with(userJwt(consumerA, "ROLE_CONSUMER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications/unread-count")
                        .with(userJwt(consumerA, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // Farmer also received NEW_ORDER and ORDER_CANCELLED notifications
        mockMvc.perform(get("/api/notifications")
                        .with(userJwt(farmer.getUser(), "ROLE_FARMER"))
                        .param("unreadOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void cancelOrder_afterShipped_isRejected() throws Exception {
        mockMvc.perform(post("/api/consumer/orders")
                        .with(userJwt(consumerA, "ROLE_CONSUMER"))
                        .header("Idempotency-Key", "p14-shipped-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + address.getId() + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated());

        Order order = orderRepository.findByUserIdAndIdempotencyKey(consumerA.getId(), "p14-shipped-key-001")
                .orElseThrow();
        FarmerOrder fo = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId()).getFirst();

        for (String st : List.of("CONFIRMED", "PACKED", "SHIPPED")) {
            mockMvc.perform(patch("/api/farmer/orders/{id}/status", fo.getId())
                            .with(userJwt(farmer.getUser(), "ROLE_FARMER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + st + "\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/consumer/orders/{id}/cancel", order.getId())
                        .with(userJwt(consumerA, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Too late\"}"))
                .andExpect(status().isConflict());
    }

    private JwtRequestPostProcessor userJwt(User user, String authority) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority(authority));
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

    private FarmerProfile createFarmer(String email, String farmName) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName("Farmer");
        user.setPhone("9876543210");
        user.setRole(Role.FARMER);
        user = userRepository.saveAndFlush(user);

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(farmName);
        profile.setCity("Ratnagiri");
        profile.setState("Maharashtra");
        profile.setApprovalStatus(ApprovalStatus.APPROVED);
        return farmerProfileRepository.saveAndFlush(profile);
    }
}
