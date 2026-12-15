package com.agriconnect.backend.service;

import java.math.BigDecimal;

public interface RazorpayGateway {

    String getPublicKeyId();

    String createOrder(BigDecimal amountInr, String receipt);

    String createRefund(String razorpayPaymentId, BigDecimal amountInr, String reason);
}
