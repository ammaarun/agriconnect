package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CreateRefundRequest;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.RefundResponse;
import com.agriconnect.backend.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Only users with the ADMIN role reach /api/admin/** (see SecurityConfig).
@RestController
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private final PaymentService paymentService;

    public AdminPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PatchMapping("/{paymentId}/cod-collected")
    public PaymentResponse markCodCollected(@PathVariable UUID paymentId) {
        return paymentService.markCodCollected(paymentId);
    }

    @PostMapping("/{paymentId}/refund")
    public ResponseEntity<RefundResponse> refundPayment(
            @PathVariable UUID paymentId,
            @Valid @RequestBody CreateRefundRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.refundPayment(paymentId, request));
    }

    @GetMapping("/{paymentId}/refunds")
    public List<RefundResponse> listRefunds(@PathVariable UUID paymentId) {
        return paymentService.listPaymentRefunds(paymentId);
    }
}
