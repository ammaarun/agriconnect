package com.agriconnect.backend.service;

import com.agriconnect.backend.exception.InvalidStateException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RazorpaySignatureVerifierTest {

    @Test
    void verifiesValidHmacSha256SignatureCaseInsensitively() {
        RazorpaySignatureVerifier verifier = new RazorpaySignatureVerifier("rzp_test_secret_123");
        String orderId = "order_Test123";
        String paymentId = "pay_Test456";
        String expected = verifier.computeHmacSha256Hex(orderId + "|" + paymentId, "rzp_test_secret_123");

        assertThat(verifier.verifyPaymentSignature(orderId, paymentId, expected)).isTrue();
        assertThat(verifier.verifyPaymentSignature(orderId, paymentId, expected.toUpperCase())).isTrue();
    }

    @Test
    void rejectsTamperedOrMissingSignatureInputs() {
        RazorpaySignatureVerifier verifier = new RazorpaySignatureVerifier("rzp_test_secret_123");
        String orderId = "order_Test123";
        String paymentId = "pay_Test456";
        String signature = verifier.computeHmacSha256Hex(orderId + "|" + paymentId, "rzp_test_secret_123");

        assertThat(verifier.verifyPaymentSignature(orderId, "pay_Tampered", signature)).isFalse();
        assertThat(verifier.verifyPaymentSignature(orderId, paymentId, "deadbeef")).isFalse();
        assertThat(verifier.verifyPaymentSignature(orderId, paymentId, null)).isFalse();
    }

    @Test
    void throwsWhenRazorpaySecretIsNotConfigured() {
        RazorpaySignatureVerifier unconfigured = new RazorpaySignatureVerifier("  ");

        assertThatThrownBy(() -> unconfigured.verifyPaymentSignature("order_1", "pay_1", "sig"))
                .isInstanceOf(InvalidStateException.class)
                .hasMessageContaining("not configured");
    }
}
