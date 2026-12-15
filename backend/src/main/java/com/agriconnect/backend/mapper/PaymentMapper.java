package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.dto.RefundResponse;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.enums.PaymentMethod;
import org.springframework.stereotype.Component;

@Component
public class PaymentMapper {

    public PaymentResponse toResponse(Payment payment, String razorpayKeyId) {
        Order order = payment.getOrder();
        String publicKey = (order.getPaymentMethod() == PaymentMethod.ONLINE && razorpayKeyId != null && !razorpayKeyId.isBlank())
                ? razorpayKeyId
                : null;

        return new PaymentResponse(
                payment.getId(),
                order.getId(),
                order.getOrderNumber(),
                order.getPaymentMethod(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getRazorpayOrderId(),
                payment.getRazorpayPaymentId(),
                publicKey,
                payment.getFailureReason(),
                payment.getPaidAt(),
                payment.getCreatedAt());
    }

    public RefundResponse toRefundResponse(Refund refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getPayment().getId(),
                refund.getFarmerOrder() != null ? refund.getFarmerOrder().getId() : null,
                refund.getAmount(),
                refund.getReason(),
                refund.getStatus(),
                refund.getRazorpayRefundId(),
                refund.getProcessedAt(),
                refund.getCreatedAt());
    }
}
