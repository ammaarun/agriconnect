package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.entity.Wishlist;
import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.RefundStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ComplaintRepository;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.repository.WishlistRepository;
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
import java.time.Instant;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardAndModerationApiTests {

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
    private AddressRepository addressRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private WishlistRepository wishlistRepository;

    @Autowired
    private WishlistItemRepository wishlistItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private FarmerOrderRepository farmerOrderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private RefundRepository refundRepository;

    @Autowired
    private ComplaintRepository complaintRepository;

    private User adminUser;
    private User consumerUser;
    private FarmerProfile farmer;
    private Product lowStockApprovedProduct;
    private OrderItem deliveredItem;
    private OrderItem placedItem;
    private Order completedOrder;

    @BeforeEach
    void setUp() {
        adminUser = createUser("phase15.admin@test.local", "Admin User", Role.ADMIN);
        consumerUser = createUser("phase15.consumer@test.local", "Meera Consumer", Role.CONSUMER);
        ConsumerProfile cp = new ConsumerProfile();
        cp.setUser(consumerUser);
        consumerProfileRepository.saveAndFlush(cp);

        User farmerUser = createUser("phase15.farmer@test.local", "Ramesh Farmer", Role.FARMER);
        farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Deccan Organics");
        farmer.setCity("Pune");
        farmer.setState("Maharashtra");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.saveAndFlush(farmer);

        Category cat = new Category();
        cat.setName("Phase15 Greens");
        cat.setSlug("phase15-greens");
        cat.setActive(true);
        cat = categoryRepository.saveAndFlush(cat);

        lowStockApprovedProduct = createProduct(farmer, cat, "Spinach", new BigDecimal("30.00"),
                new BigDecimal("3.00"), ApprovalStatus.APPROVED);
        createProduct(farmer, cat, "Kale", new BigDecimal("80.00"),
                BigDecimal.ZERO, ApprovalStatus.PENDING);

        Address addr = new Address();
        addr.setUser(consumerUser);
        addr.setRecipientName("Meera");
        addr.setPhone("9876543210");
        addr.setAddressLine1("10 FC Road");
        addr.setCity("Pune");
        addr.setState("Maharashtra");
        addr.setPincode("411004");
        addr.setDefaultAddress(true);
        addressRepository.saveAndFlush(addr);

        Cart cart = new Cart();
        cart.setUser(consumerUser);
        cart = cartRepository.saveAndFlush(cart);
        CartItem ci = new CartItem();
        ci.setCart(cart);
        ci.setProduct(lowStockApprovedProduct);
        ci.setQuantity(new BigDecimal("1.00"));
        cartItemRepository.saveAndFlush(ci);

        Wishlist wishlist = new Wishlist();
        wishlist.setUser(consumerUser);
        wishlist = wishlistRepository.saveAndFlush(wishlist);
        WishlistItem wi = new WishlistItem();
        wi.setWishlist(wishlist);
        wi.setProduct(lowStockApprovedProduct);
        wishlistItemRepository.saveAndFlush(wi);

        completedOrder = createOrder(consumerUser, "AGR-P15-DONE", OrderStatus.COMPLETED, new BigDecimal("300.00"));
        FarmerOrder deliveredFo = createFarmerOrder(completedOrder, farmer, FarmerOrderStatus.DELIVERED,
                new BigDecimal("300.00"));
        deliveredItem = createOrderItem(deliveredFo, lowStockApprovedProduct, new BigDecimal("30.00"),
                new BigDecimal("10.00"));

        Order activeOrder = createOrder(consumerUser, "AGR-P15-ACTV", OrderStatus.PLACED, new BigDecimal("150.00"));
        FarmerOrder placedFo = createFarmerOrder(activeOrder, farmer, FarmerOrderStatus.PLACED,
                new BigDecimal("150.00"));
        placedItem = createOrderItem(placedFo, lowStockApprovedProduct, new BigDecimal("30.00"),
                new BigDecimal("5.00"));

        Payment payment = new Payment();
        payment.setOrder(completedOrder);
        payment.setAmount(new BigDecimal("300.00"));
        payment.setCurrency("INR");
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setRazorpayOrderId("order_p15_1");
        payment.setRazorpayPaymentId("pay_p15_1");
        payment.setPaidAt(Instant.now());
        payment = paymentRepository.saveAndFlush(payment);

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setAmount(new BigDecimal("50.00"));
        refund.setReason("Goodwill credit");
        refund.setStatus(RefundStatus.PROCESSED);
        refund.setProcessedAt(Instant.now());
        refundRepository.saveAndFlush(refund);
    }

    @Test
    void dashboards_farmerConsumerAndAdminReturnAccurateMetricsAndEnforceRoles() throws Exception {
        // Role checks
        mockMvc.perform(get("/api/farmer/dashboard").with(userJwt(consumerUser, "ROLE_CONSUMER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/consumer/dashboard").with(userJwt(farmer.getUser(), "ROLE_FARMER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/dashboard").with(userJwt(consumerUser, "ROLE_CONSUMER")))
                .andExpect(status().isForbidden());

        // Farmer dashboard
        mockMvc.perform(get("/api/farmer/dashboard").with(userJwt(farmer.getUser(), "ROLE_FARMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.totalActiveProducts").value(2))
                .andExpect(jsonPath("$.approvedProducts").value(1))
                .andExpect(jsonPath("$.pendingProducts").value(1))
                .andExpect(jsonPath("$.lowStockProducts").value(1))
                .andExpect(jsonPath("$.outOfStockProducts").value(1))
                .andExpect(jsonPath("$.totalOrders").value(2))
                .andExpect(jsonPath("$.pendingOrders").value(1))
                .andExpect(jsonPath("$.deliveredOrders").value(1))
                .andExpect(jsonPath("$.totalEarnings").value(300.00))
                .andExpect(jsonPath("$.pendingEarnings").value(150.00))
                .andExpect(jsonPath("$.recentOrders.length()").value(2));

        // Consumer dashboard
        mockMvc.perform(get("/api/consumer/dashboard").with(userJwt(consumerUser, "ROLE_CONSUMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(2))
                .andExpect(jsonPath("$.activeOrders").value(1))
                .andExpect(jsonPath("$.completedOrders").value(1))
                .andExpect(jsonPath("$.totalSpent").value(450.00))
                .andExpect(jsonPath("$.cartItemCount").value(1))
                .andExpect(jsonPath("$.wishlistItemCount").value(1))
                .andExpect(jsonPath("$.savedAddressCount").value(1))
                .andExpect(jsonPath("$.recentOrders.length()").value(2));

        // Admin dashboard
        mockMvc.perform(get("/api/admin/dashboard").with(userJwt(adminUser, "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers", greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.approvedFarmers", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.totalOrders", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.grossRevenue", greaterThanOrEqualTo(300.0)))
                .andExpect(jsonPath("$.totalRefunded", greaterThanOrEqualTo(50.0)));
    }

    @Test
    void reviewsComplaintsAndAdminMonitoring_endToEndWorks() throws Exception {
        // Cannot review undelivered item
        mockMvc.perform(post("/api/consumer/reviews")
                        .with(userJwt(consumerUser, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderItemId": "%s",
                                  "rating": 5,
                                  "comment": "Too early"
                                }
                                """.formatted(placedItem.getId())))
                .andExpect(status().isConflict());

        // Review delivered item
        mockMvc.perform(post("/api/consumer/reviews")
                        .with(userJwt(consumerUser, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderItemId": "%s",
                                  "rating": 4,
                                  "comment": "Fresh leaves!"
                                }
                                """.formatted(deliveredItem.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.status").value("VISIBLE"));

        // Duplicate review rejected
        mockMvc.perform(post("/api/consumer/reviews")
                        .with(userJwt(consumerUser, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderItemId": "%s",
                                  "rating": 5
                                }
                                """.formatted(deliveredItem.getId())))
                .andExpect(status().isConflict());

        // Public product reviews summary
        mockMvc.perform(get("/api/products/{id}/reviews", lowStockApprovedProduct.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(4.0))
                .andExpect(jsonPath("$.totalReviews").value(1));

        // Consumer creates complaint & admin resolves it
        mockMvc.perform(post("/api/consumer/complaints")
                        .with(userJwt(consumerUser, "ROLE_CONSUMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "%s",
                                  "subject": "Weight discrepancy",
                                  "description": "Packet felt slightly light."
                                }
                                """.formatted(completedOrder.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"));

        var complaint = complaintRepository.findByUserIdOrderByCreatedAtDesc(
                consumerUser.getId(), PageRequest.of(0, 5)).getContent().getFirst();

        mockMvc.perform(patch("/api/admin/complaints/{id}/resolve", complaint.getId())
                        .with(userJwt(adminUser, "ROLE_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "RESOLVED",
                                  "adminResponse": "Issued partial refund credit."
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedByName").value("Admin User"));

        // Admin monitoring: users, block consumer, forbid blocking admin, list orders & payments
        mockMvc.perform(get("/api/admin/users").with(userJwt(adminUser, "ROLE_ADMIN")).param("role", "CONSUMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)));

        mockMvc.perform(patch("/api/admin/users/{id}/status", consumerUser.getId())
                        .with(userJwt(adminUser, "ROLE_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        mockMvc.perform(patch("/api/admin/users/{id}/status", adminUser.getId())
                        .with(userJwt(adminUser, "ROLE_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/admin/orders").with(userJwt(adminUser, "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)));

        mockMvc.perform(get("/api/admin/payments").with(userJwt(adminUser, "ROLE_ADMIN"))
                        .param("status", "SUCCESS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)));
    }

    private JwtRequestPostProcessor userJwt(User user, String authority) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority(authority));
    }

    private User createUser(String email, String fullName, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("hashed-placeholder");
        u.setFullName(fullName);
        u.setPhone("9876543210");
        u.setRole(role);
        return userRepository.saveAndFlush(u);
    }

    private Product createProduct(FarmerProfile farmer, Category cat, String name,
                                  BigDecimal price, BigDecimal qty, ApprovalStatus status) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(cat);
        p.setName(name);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(FarmingType.ORGANIC);
        p.setApprovalStatus(status);
        p.setActive(true);
        return productRepository.saveAndFlush(p);
    }

    private Order createOrder(User user, String number, OrderStatus status, BigDecimal total) {
        Order o = new Order();
        o.setOrderNumber(number);
        o.setUser(user);
        o.setStatus(status);
        o.setPaymentMethod(PaymentMethod.ONLINE);
        o.setSubtotal(total);
        o.setDeliveryCharge(BigDecimal.ZERO);
        o.setTotalAmount(total);
        o.setShippingName("Meera");
        o.setShippingPhone("9876543210");
        o.setShippingAddressLine1("10 FC Road");
        o.setShippingCity("Pune");
        o.setShippingState("Maharashtra");
        o.setShippingPincode("411004");
        return orderRepository.saveAndFlush(o);
    }

    private FarmerOrder createFarmerOrder(Order order, FarmerProfile farmer,
                                          FarmerOrderStatus status, BigDecimal total) {
        FarmerOrder fo = new FarmerOrder();
        fo.setOrder(order);
        fo.setFarmer(farmer);
        fo.setStatus(status);
        fo.setSubtotal(total);
        fo.setDeliveryCharge(BigDecimal.ZERO);
        fo.setTotalAmount(total);
        if (status == FarmerOrderStatus.DELIVERED) {
            fo.setDeliveredAt(Instant.now());
        }
        return farmerOrderRepository.saveAndFlush(fo);
    }

    private OrderItem createOrderItem(FarmerOrder fo, Product product, BigDecimal unitPrice, BigDecimal qty) {
        OrderItem item = new OrderItem();
        item.setFarmerOrder(fo);
        item.setProduct(product);
        item.setProductName(product.getName());
        item.setUnit(product.getUnit());
        item.setUnitPrice(unitPrice);
        item.setQuantity(qty);
        item.setLineTotal(unitPrice.multiply(qty));
        return orderItemRepository.saveAndFlush(item);
    }
}
