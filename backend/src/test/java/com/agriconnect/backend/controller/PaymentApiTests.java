package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.RazorpayGateway;
import com.agriconnect.backend.service.RazorpaySignatureVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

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
@TestPropertySource(properties = {
        "app.razorpay.key-id=rzp_test_sample_key",
        "app.razorpay.key-secret=test_razorpay_secret_123"
})
class PaymentApiTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RazorpayGateway razorpayGateway;

    @Autowired
    private RazorpaySignatureVerifier signatureVerifier;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ConsumerProfileRepository consumerProfileRepository;

    @Autowired
    private FarmerProfileRepository farmerProfileRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private FarmerOrderRepository farmerOrderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    private User consumerA;
    private User consumerB;
    private Order onlineOrder;
    private Order codOrder;
    private FarmerOrder onlineFarmerOrder;

    @BeforeEach
    void setUp() {
        consumerA = createConsumer("phase13.consumera@test.local", "Consumer A");
        consumerB = createConsumer("phase13.consumerb@test.local", "Consumer B");
        FarmerProfile farmer = createFarmer("phase13.farmer@test.local", "Phase13 Farm");

        onlineOrder = createOrder(consumerA, "AGR-P13-ONLINE-1", PaymentMethod.ONLINE, new BigDecimal("500.00"));
        onlineFarmerOrder = createFarmerOrder(onlineOrder, farmer, new BigDecimal("500.00"));
        codOrder = createOrder(consumerA, "AGR-P13-COD-1", PaymentMethod.COD, new BigDecimal("240.00"));
        createFarmerOrder(codOrder, farmer, new BigDecimal("240.00"));

        when(razorpayGateway.getPublicKeyId()).thenReturn("rzp_test_sample_key");
        when(razorpayGateway.createOrder(any(), eq("AGR-P13-ONLINE-1")))
                .thenReturn("order_rzp_111", "order_rzp_222");
        when(razorpayGateway.createRefund(eq("pay_rzp_999"), any(), any()))
                .thenReturn("rfnd_rzp_001");
    }

    @Test
    void razorpayFlow_createVerifyFailureRetryAndPreventDuplicatePayment() throws Exception {
        // Cannot create Razorpay order for COD order
        mockMvc.perform(post("/api/consumer/payments/razorpay/order")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + codOrder.getId() + "\"}"))
                .andExpect(status().isConflict());

        // Another consumer forbidden
        mockMvc.perform(post("/api/consumer/payments/razorpay/order")
                        .with(consumerJwt(consumerB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + onlineOrder.getId() + "\"}"))
                .andExpect(status().isForbidden());

        // Create first Razorpay order
        mockMvc.perform(post("/api/consumer/payments/razorpay/order")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + onlineOrder.getId() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.razorpayOrderId").value("order_rzp_111"))
                .andExpect(jsonPath("$.razorpayKeyId").value("rzp_test_sample_key"))
                .andExpect(jsonPath("$.amount").value(500.00));

        // Record failure -> payment transitions to FAILED
        mockMvc.perform(post("/api/consumer/payments/razorpay/failure")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "%s",
                                  "razorpayOrderId": "order_rzp_111",
                                  "failureReason": "UPI timeout"
                                }
                                """.formatted(onlineOrder.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("UPI timeout"));

        // Retry creates second Razorpay order
        mockMvc.perform(post("/api/consumer/payments/razorpay/order")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + onlineOrder.getId() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_rzp_222"));

        // Invalid signature fails with 400
        mockMvc.perform(post("/api/consumer/payments/razorpay/verify")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "%s",
                                  "razorpayOrderId": "order_rzp_222",
                                  "razorpayPaymentId": "pay_rzp_999",
                                  "razorpaySignature": "tampered_signature"
                                }
                                """.formatted(onlineOrder.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Payment signature verification failed"));

        // Real HMAC-SHA256 signature verification succeeds
        String validSignature = signatureVerifier.computeHmacSha256Hex(
                "order_rzp_222|pay_rzp_999", "test_razorpay_secret_123");

        mockMvc.perform(post("/api/consumer/payments/razorpay/verify")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "%s",
                                  "razorpayOrderId": "order_rzp_222",
                                  "razorpayPaymentId": "pay_rzp_999",
                                  "razorpaySignature": "%s"
                                }
                                """.formatted(onlineOrder.getId(), validSignature)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.razorpayPaymentId").value("pay_rzp_999"))
                .andExpect(jsonPath("$.paidAt").isNotEmpty());

        // Duplicate payment attempt blocked
        mockMvc.perform(post("/api/consumer/payments/razorpay/order")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + onlineOrder.getId() + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This order has already been paid"));

        // Consumer lists payments for the order
        mockMvc.perform(get("/api/consumer/payments/order/{orderId}", onlineOrder.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void refundFlow_processesPartialRefundAndPreventsOverRefund() throws Exception {
        Payment paid = new Payment();
        paid.setOrder(onlineOrder);
        paid.setAmount(new BigDecimal("500.00"));
        paid.setCurrency("INR");
        paid.setStatus(PaymentStatus.SUCCESS);
        paid.setRazorpayOrderId("order_rzp_paid");
        paid.setRazorpayPaymentId("pay_rzp_999");
        paid = paymentRepository.saveAndFlush(paid);

        // Partial refund 200
        mockMvc.perform(post("/api/admin/payments/{id}/refund", paid.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "farmerOrderId": "%s",
                                  "amount": 200.00,
                                  "reason": "Partial item unavailable"
                                }
                                """.formatted(onlineFarmerOrder.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROCESSED"))
                .andExpect(jsonPath("$.razorpayRefundId").value("rfnd_rzp_001"))
                .andExpect(jsonPath("$.amount").value(200.00));

        // Attempting 350 (> remaining 300) fails
        mockMvc.perform(post("/api/admin/payments/{id}/refund", paid.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 350.00,
                                  "reason": "Too high"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/payments/{id}/refunds", paid.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void codFlow_consumerInitiatesAndAdminMarksCollected() throws Exception {
        mockMvc.perform(post("/api/consumer/payments/cod")
                        .with(consumerJwt(consumerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + codOrder.getId() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(240.00));

        Payment codPayment = paymentRepository.findByOrderIdOrderByCreatedAtDesc(codOrder.getId()).getFirst();

        // Consumer cannot call admin cod-collected endpoint
        mockMvc.perform(patch("/api/admin/payments/{id}/cod-collected", codPayment.getId())
                        .with(consumerJwt(consumerA)))
                .andExpect(status().isForbidden());

        // Admin marks COD collected
        mockMvc.perform(patch("/api/admin/payments/{id}/cod-collected", codPayment.getId())
                        .with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.paidAt").isNotEmpty());
    }

    private JwtRequestPostProcessor consumerJwt(User user) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CONSUMER"));
    }

    private JwtRequestPostProcessor adminJwt() {
        return jwt()
                .jwt(builder -> builder.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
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
        profile.setCity("Pune");
        profile.setState("Maharashtra");
        profile.setApprovalStatus(ApprovalStatus.APPROVED);
        return farmerProfileRepository.saveAndFlush(profile);
    }

    private Order createOrder(User user, String orderNumber, PaymentMethod method, BigDecimal total) {
        Order order = new Order();
        order.setOrderNumber(orderNumber);
        order.setUser(user);
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentMethod(method);
        order.setSubtotal(total);
        order.setDeliveryCharge(BigDecimal.ZERO);
        order.setTotalAmount(total);
        order.setShippingName("Asha");
        order.setShippingPhone("9876543210");
        order.setShippingAddressLine1("12 MG Road");
        order.setShippingCity("Pune");
        order.setShippingState("Maharashtra");
        order.setShippingPincode("411001");
        return orderRepository.saveAndFlush(order);
    }

    private FarmerOrder createFarmerOrder(Order order, FarmerProfile farmer, BigDecimal total) {
        FarmerOrder fo = new FarmerOrder();
        fo.setOrder(order);
        fo.setFarmer(farmer);
        fo.setStatus(FarmerOrderStatus.PLACED);
        fo.setSubtotal(total);
        fo.setDeliveryCharge(BigDecimal.ZERO);
        fo.setTotalAmount(total);
        return farmerOrderRepository.saveAndFlush(fo);
    }
}
