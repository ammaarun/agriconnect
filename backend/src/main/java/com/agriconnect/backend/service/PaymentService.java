package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CreateRefundRequest;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.RecordPaymentFailureRequest;
import com.agriconnect.backend.dto.RefundResponse;
import com.agriconnect.backend.dto.VerifyRazorpayPaymentRequest;

import java.util.List;
import java.util.UUID;

public interface PaymentService {

    PaymentResponse createRazorpayOrder(UUID userId, UUID orderId);

    PaymentResponse verifyRazorpayPayment(UUID userId, VerifyRazorpayPaymentRequest request);

    PaymentResponse recordRazorpayFailure(UUID userId, RecordPaymentFailureRequest request);

    PaymentResponse initiateCodPayment(UUID userId, UUID orderId);

    List<PaymentResponse> listOrderPayments(UUID userId, UUID orderId);

    PaymentResponse markCodCollected(UUID paymentId);

    RefundResponse refundPayment(UUID paymentId, CreateRefundRequest request);

    List<RefundResponse> listPaymentRefunds(UUID paymentId);
}
