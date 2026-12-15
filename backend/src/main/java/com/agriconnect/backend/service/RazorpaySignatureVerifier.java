package com.agriconnect.backend.service;

import com.agriconnect.backend.exception.InvalidStateException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

@Component
public class RazorpaySignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private final String keySecret;

    public RazorpaySignatureVerifier(@Value("${app.razorpay.key-secret:}") String keySecret) {
        this.keySecret = keySecret;
    }

    public boolean verifyPaymentSignature(String razorpayOrderId,
                                          String razorpayPaymentId,
                                          String providedSignature) {
        if (keySecret == null || keySecret.isBlank()) {
            throw new InvalidStateException("Razorpay secret key is not configured");
        }
        if (razorpayOrderId == null || razorpayPaymentId == null || providedSignature == null) {
            return false;
        }

        String payload = razorpayOrderId + "|" + razorpayPaymentId;
        String expectedSignature = computeHmacSha256Hex(payload, keySecret);
        String normalizedProvided = providedSignature.trim().toLowerCase(Locale.ROOT);

        return MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                normalizedProvided.getBytes(StandardCharsets.UTF_8));
    }

    public String computeHmacSha256Hex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec secretKey = new SecretKeySpec(
                    secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(secretKey);
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }
}
