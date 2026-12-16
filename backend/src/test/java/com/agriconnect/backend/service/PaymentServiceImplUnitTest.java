package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.VerifyRazorpayPaymentRequest;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.mapper.PaymentMapper;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.service.impl.PaymentServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplUnitTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private RefundRepository refundRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private FarmerOrderRepository farmerOrderRepository;
    @Mock
    private RazorpayGateway razorpayGateway;
    @Mock
    private RazorpaySignatureVerifier signatureVerifier;
    @Mock
    private NotificationService notificationService;

    private PaymentServiceImpl paymentService;
    private UUID ownerId;
    private UUID orderId;
    private Order onlineOrder;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentServiceImpl(
                paymentRepository,
                refundRepository,
                orderRepository,
                farmerOrderRepository,
                razorpayGateway,
                signatureVerifier,
                notificationService,
                new PaymentMapper());

        ownerId = UUID.randomUUID();
        User owner = new User();
        ReflectionTestUtils.setField(owner, "id", ownerId);

        orderId = UUID.randomUUID();
        onlineOrder = new Order();
        ReflectionTestUtils.setField(onlineOrder, "id", orderId);
        onlineOrder.setUser(owner);
        onlineOrder.setOrderNumber("ORD-1001");
        onlineOrder.setPaymentMethod(PaymentMethod.ONLINE);
        onlineOrder.setStatus(OrderStatus.PLACED);
        onlineOrder.setTotalAmount(new BigDecimal("420.00"));
    }

    @Test
    void rejectsOrderOwnedByAnotherConsumer() {
        when(orderRepository.findWithUserById(orderId)).thenReturn(Optional.of(onlineOrder));

        assertThatThrownBy(() -> paymentService.createRazorpayOrder(UUID.randomUUID(), orderId))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void preventsDuplicatePaymentAfterOrderAlreadyPaid() {
        when(orderRepository.findWithUserById(orderId)).thenReturn(Optional.of(onlineOrder));
        when(paymentRepository.existsByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS)).thenReturn(true);

        assertThatThrownBy(() -> paymentService.createRazorpayOrder(ownerId, orderId))
                .isInstanceOf(InvalidStateException.class)
                .hasMessageContaining("already been paid");
    }

    @Test
    void rejectsInvalidRazorpaySignatureDuringVerification() {
        Payment pending = new Payment();
        ReflectionTestUtils.setField(pending, "id", UUID.randomUUID());
        pending.setOrder(onlineOrder);
        pending.setStatus(PaymentStatus.PENDING);
        pending.setRazorpayOrderId("order_rzp_1");

        when(orderRepository.findWithUserById(orderId)).thenReturn(Optional.of(onlineOrder));
        when(paymentRepository.existsByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS)).thenReturn(false);
        when(paymentRepository.existsByRazorpayPaymentId("pay_rzp_1")).thenReturn(false);
        when(paymentRepository.findByRazorpayOrderId("order_rzp_1")).thenReturn(Optional.of(pending));
        when(signatureVerifier.verifyPaymentSignature("order_rzp_1", "pay_rzp_1", "bad-sig")).thenReturn(false);

        assertThatThrownBy(() -> paymentService.verifyRazorpayPayment(
                ownerId, new VerifyRazorpayPaymentRequest(orderId, "order_rzp_1", "pay_rzp_1", "bad-sig")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("signature");
    }

    @Test
    void recordsCodPaymentForCodOrder() {
        onlineOrder.setPaymentMethod(PaymentMethod.COD);
        when(orderRepository.findWithUserById(orderId)).thenReturn(Optional.of(onlineOrder));
        when(paymentRepository.existsByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS)).thenReturn(false);
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByCreatedAtDesc(orderId, PaymentStatus.PENDING))
                .thenReturn(Optional.empty());
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
            return p;
        });

        PaymentResponse response = paymentService.initiateCodPayment(ownerId, orderId);

        assertThat(response.paymentMethod()).isEqualTo(PaymentMethod.COD);
        assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.amount()).isEqualByComparingTo("420.00");
    }
}
