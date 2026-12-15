package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.RazorpayGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

@Service
public class RazorpayRestGateway implements RazorpayGateway {

    private static final BigDecimal PAISE_MULTIPLIER = new BigDecimal("100");

    private final RestClient restClient;
    private final String keyId;
    private final String keySecret;

    public RazorpayRestGateway(@Value("${app.razorpay.base-url:https://api.razorpay.com}") String baseUrl,
                               @Value("${app.razorpay.key-id:}") String keyId,
                               @Value("${app.razorpay.key-secret:}") String keySecret) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    @Override
    public String getPublicKeyId() {
        return keyId;
    }

    @Override
    public String createOrder(BigDecimal amountInr, String receipt) {
        assertConfigured();
        long amountPaise = toPaise(amountInr);

        Map<String, Object> payload = Map.of(
                "amount", amountPaise,
                "currency", "INR",
                "receipt", receipt);

        try {
            RazorpayOrderApiResponse response = restClient.post()
                    .uri("/v1/orders")
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(RazorpayOrderApiResponse.class);

            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new InvalidStateException("Razorpay returned an empty order response");
            }
            return response.id();
        } catch (RestClientException ex) {
            throw new InvalidStateException("Failed to create Razorpay order: " + ex.getMessage());
        }
    }

    @Override
    public String createRefund(String razorpayPaymentId, BigDecimal amountInr, String reason) {
        assertConfigured();
        long amountPaise = toPaise(amountInr);

        Map<String, Object> payload = Map.of(
                "amount", amountPaise,
                "notes", Map.of("reason", reason));

        try {
            RazorpayRefundApiResponse response = restClient.post()
                    .uri("/v1/payments/{paymentId}/refund", razorpayPaymentId)
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(RazorpayRefundApiResponse.class);

            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new InvalidStateException("Razorpay returned an empty refund response");
            }
            return response.id();
        } catch (RestClientException ex) {
            throw new InvalidStateException("Failed to process Razorpay refund: " + ex.getMessage());
        }
    }

    private void assertConfigured() {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new InvalidStateException("Razorpay API credentials are not configured");
        }
    }

    private long toPaise(BigDecimal amountInr) {
        return amountInr.multiply(PAISE_MULTIPLIER).longValueExact();
    }

    private String basicAuthHeader() {
        String credentials = keyId + ":" + keySecret;
        String encoded = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        return "Basic " + encoded;
    }

    private record RazorpayOrderApiResponse(String id, String status) {
    }

    private record RazorpayRefundApiResponse(String id, String status) {
    }
}
