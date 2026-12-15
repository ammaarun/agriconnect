package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CreateCodPaymentRequest;
import com.agriconnect.backend.dto.CreateRazorpayOrderRequest;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.RecordPaymentFailureRequest;
import com.agriconnect.backend.dto.VerifyRazorpayPaymentRequest;
import com.agriconnect.backend.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/payments")
public class ConsumerPaymentController {

    private final PaymentService paymentService;

    public ConsumerPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/razorpay/order")
    public ResponseEntity<PaymentResponse> createRazorpayOrder(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateRazorpayOrderRequest request) {
        PaymentResponse response = paymentService.createRazorpayOrder(
                UUID.fromString(jwt.getSubject()), request.orderId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/razorpay/verify")
    public PaymentResponse verifyRazorpayPayment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VerifyRazorpayPaymentRequest request) {
        return paymentService.verifyRazorpayPayment(UUID.fromString(jwt.getSubject()), request);
    }

    @PostMapping("/razorpay/failure")
    public PaymentResponse recordRazorpayFailure(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RecordPaymentFailureRequest request) {
        return paymentService.recordRazorpayFailure(UUID.fromString(jwt.getSubject()), request);
    }

    @PostMapping("/cod")
    public ResponseEntity<PaymentResponse> initiateCodPayment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateCodPaymentRequest request) {
        PaymentResponse response = paymentService.initiateCodPayment(
                UUID.fromString(jwt.getSubject()), request.orderId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/order/{orderId}")
    public List<PaymentResponse> listOrderPayments(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID orderId) {
        return paymentService.listOrderPayments(UUID.fromString(jwt.getSubject()), orderId);
    }
}
