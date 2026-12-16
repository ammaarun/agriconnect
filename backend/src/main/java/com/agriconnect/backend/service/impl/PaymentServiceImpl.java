package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CreateRefundRequest;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.RecordPaymentFailureRequest;
import com.agriconnect.backend.dto.RefundResponse;
import com.agriconnect.backend.dto.VerifyRazorpayPaymentRequest;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.enums.NotificationType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.RefundStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.PaymentMapper;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.service.NotificationService;
import com.agriconnect.backend.service.PaymentService;
import com.agriconnect.backend.service.RazorpayGateway;
import com.agriconnect.backend.service.RazorpaySignatureVerifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final OrderRepository orderRepository;
    private final FarmerOrderRepository farmerOrderRepository;
    private final RazorpayGateway razorpayGateway;
    private final RazorpaySignatureVerifier signatureVerifier;
    private final NotificationService notificationService;
    private final PaymentMapper paymentMapper;

    public PaymentServiceImpl(PaymentRepository paymentRepository,
                              RefundRepository refundRepository,
                              OrderRepository orderRepository,
                              FarmerOrderRepository farmerOrderRepository,
                              RazorpayGateway razorpayGateway,
                              RazorpaySignatureVerifier signatureVerifier,
                              NotificationService notificationService,
                              PaymentMapper paymentMapper) {
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.orderRepository = orderRepository;
        this.farmerOrderRepository = farmerOrderRepository;
        this.razorpayGateway = razorpayGateway;
        this.signatureVerifier = signatureVerifier;
        this.notificationService = notificationService;
        this.paymentMapper = paymentMapper;
    }

    @Override
    @Transactional
    public PaymentResponse createRazorpayOrder(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        if (order.getPaymentMethod() != PaymentMethod.ONLINE) {
            throw new InvalidStateException("This order uses Cash on Delivery");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Cannot process payment for a cancelled order");
        }
        assertNotAlreadyPaid(order.getId());

        Payment existingPending = paymentRepository
                .findFirstByOrderIdAndStatusOrderByCreatedAtDesc(order.getId(), PaymentStatus.PENDING)
                .orElse(null);
        if (existingPending != null && existingPending.getRazorpayOrderId() != null) {
            return paymentMapper.toResponse(existingPending, razorpayGateway.getPublicKeyId());
        }

        String razorpayOrderId = razorpayGateway.createOrder(order.getTotalAmount(), order.getOrderNumber());

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency("INR");
        payment.setStatus(PaymentStatus.PENDING);
        payment.setRazorpayOrderId(razorpayOrderId);

        return paymentMapper.toResponse(
                paymentRepository.saveAndFlush(payment), razorpayGateway.getPublicKeyId());
    }

    @Override
    @Transactional
    public PaymentResponse verifyRazorpayPayment(UUID userId, VerifyRazorpayPaymentRequest request) {
        Order order = findOwnedOrder(userId, request.orderId());
        if (order.getPaymentMethod() != PaymentMethod.ONLINE) {
            throw new InvalidStateException("This order uses Cash on Delivery");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Cannot verify payment for a cancelled order");
        }
        assertNotAlreadyPaid(order.getId());

        if (paymentRepository.existsByRazorpayPaymentId(request.razorpayPaymentId())) {
            throw new DuplicateResourceException("This Razorpay payment ID has already been recorded");
        }

        Payment payment = paymentRepository.findByRazorpayOrderId(request.razorpayOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));

        if (!payment.getOrder().getId().equals(order.getId())) {
            throw new BadRequestException("Payment does not belong to the specified order");
        }
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new InvalidStateException("Payment is already in " + payment.getStatus() + " state");
        }

        boolean valid = signatureVerifier.verifyPaymentSignature(
                request.razorpayOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature());
        if (!valid) {
            throw new BadRequestException("Payment signature verification failed");
        }

        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setRazorpayPaymentId(request.razorpayPaymentId());
        payment.setFailureReason(null);
        payment.setPaidAt(Instant.now());

        Payment saved = paymentRepository.saveAndFlush(payment);
        notificationService.notify(
                order.getUser(),
                NotificationType.PAYMENT_SUCCESS,
                "Payment Successful",
                "Payment of INR " + saved.getAmount() + " for order " + order.getOrderNumber() + " succeeded.",
                order.getId());

        return paymentMapper.toResponse(saved, razorpayGateway.getPublicKeyId());
    }

    @Override
    @Transactional
    public PaymentResponse recordRazorpayFailure(UUID userId, RecordPaymentFailureRequest request) {
        Order order = findOwnedOrder(userId, request.orderId());
        assertNotAlreadyPaid(order.getId());

        Payment payment = paymentRepository.findByRazorpayOrderId(request.razorpayOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));

        if (!payment.getOrder().getId().equals(order.getId())) {
            throw new BadRequestException("Payment does not belong to the specified order");
        }
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new InvalidStateException("Payment is already in " + payment.getStatus() + " state");
        }

        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailureReason(request.failureReason().trim());

        Payment saved = paymentRepository.saveAndFlush(payment);
        notificationService.notify(
                order.getUser(),
                NotificationType.PAYMENT_FAILED,
                "Payment Failed",
                "Payment for order " + order.getOrderNumber() + " failed: " + saved.getFailureReason(),
                order.getId());

        return paymentMapper.toResponse(saved, razorpayGateway.getPublicKeyId());
    }

    @Override
    @Transactional
    public PaymentResponse initiateCodPayment(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        if (order.getPaymentMethod() != PaymentMethod.COD) {
            throw new InvalidStateException("This order requires online payment");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Cannot process payment for a cancelled order");
        }
        assertNotAlreadyPaid(order.getId());

        Payment existingPending = paymentRepository
                .findFirstByOrderIdAndStatusOrderByCreatedAtDesc(order.getId(), PaymentStatus.PENDING)
                .orElse(null);
        if (existingPending != null) {
            return paymentMapper.toResponse(existingPending, null);
        }

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency("INR");
        payment.setStatus(PaymentStatus.PENDING);

        return paymentMapper.toResponse(paymentRepository.saveAndFlush(payment), null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponse> listOrderPayments(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        return paymentRepository.findByOrderIdOrderByCreatedAtDesc(order.getId()).stream()
                .map(p -> paymentMapper.toResponse(p, razorpayGateway.getPublicKeyId()))
                .toList();
    }

    @Override
    @Transactional
    public PaymentResponse markCodCollected(UUID paymentId) {
        Payment payment = paymentRepository.findWithOrderById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        Order order = payment.getOrder();

        if (order.getPaymentMethod() != PaymentMethod.COD) {
            throw new InvalidStateException("Only Cash on Delivery payments can be marked collected");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Cannot collect payment for a cancelled order");
        }
        assertNotAlreadyPaid(order.getId());
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new InvalidStateException("Payment is already in " + payment.getStatus() + " state");
        }

        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setPaidAt(Instant.now());
        Payment saved = paymentRepository.saveAndFlush(payment);
        notificationService.notify(
                order.getUser(),
                NotificationType.PAYMENT_SUCCESS,
                "COD Payment Collected",
                "Cash on Delivery payment of INR " + saved.getAmount() + " for order "
                        + order.getOrderNumber() + " has been collected.",
                order.getId());
        return paymentMapper.toResponse(saved, null);
    }

    @Override
    @Transactional
    public RefundResponse refundPayment(UUID paymentId, CreateRefundRequest request) {
        Payment payment = paymentRepository.findWithOrderById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new InvalidStateException("Only successful payments can be refunded");
        }

        FarmerOrder farmerOrder = null;
        if (request.farmerOrderId() != null) {
            farmerOrder = farmerOrderRepository.findWithDetailsById(request.farmerOrderId())
                    .orElseThrow(() -> new ResourceNotFoundException("Farmer order not found"));
            if (!farmerOrder.getOrder().getId().equals(payment.getOrder().getId())) {
                throw new BadRequestException("Farmer order does not belong to this payment's order");
            }
        }

        BigDecimal alreadyRefunded = refundRepository
                .findByPaymentIdAndStatusIn(payment.getId(), List.of(RefundStatus.PENDING, RefundStatus.PROCESSED))
                .stream()
                .map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remaining = payment.getAmount().subtract(alreadyRefunded);
        if (request.amount().compareTo(remaining) > 0) {
            throw new BadRequestException(
                    "Refund amount exceeds remaining refundable balance (" + remaining + ")");
        }

        String reason = request.reason().trim();
        String razorpayRefundId = null;
        if (payment.getOrder().getPaymentMethod() == PaymentMethod.ONLINE
                && payment.getRazorpayPaymentId() != null) {
            razorpayRefundId = razorpayGateway.createRefund(
                    payment.getRazorpayPaymentId(), request.amount(), reason);
        }

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setFarmerOrder(farmerOrder);
        refund.setAmount(request.amount());
        refund.setReason(reason);
        refund.setStatus(RefundStatus.PROCESSED);
        refund.setRazorpayRefundId(razorpayRefundId);
        refund.setProcessedAt(Instant.now());

        return paymentMapper.toRefundResponse(refundRepository.saveAndFlush(refund));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundResponse> listPaymentRefunds(UUID paymentId) {
        if (!paymentRepository.existsById(paymentId)) {
            throw new ResourceNotFoundException("Payment not found");
        }
        return refundRepository.findByPaymentIdOrderByCreatedAtDesc(paymentId).stream()
                .map(paymentMapper::toRefundResponse)
                .toList();
    }

    private Order findOwnedOrder(UUID userId, UUID orderId) {
        Order order = orderRepository.findWithUserById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!order.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You do not own this order");
        }
        return order;
    }

    private void assertNotAlreadyPaid(UUID orderId) {
        if (paymentRepository.existsByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS)) {
            throw new InvalidStateException("This order has already been paid");
        }
    }
}
