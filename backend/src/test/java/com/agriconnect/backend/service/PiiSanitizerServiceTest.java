package com.agriconnect.backend.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PiiSanitizerServiceTest {

    private final PiiSanitizerService sanitizer = new PiiSanitizerService();

    @Test
    void redactsPersonalIdentifiersBeforeSendingToMeko() {
        String raw = "My name is Ramesh Kumar, email ramesh@example.com, phone +91 9876543210, "
                + "Address: 42 MG Road, 560001, order ORD-12345, card 4111 2222 3333 4444, "
                + "api_key=mko_tkn_secret123, token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.abcdef123456";

        PiiSanitizerService.SanitizationResult result = sanitizer.sanitizeWithReport(raw);

        assertThat(result.clean()).isFalse();
        assertThat(result.redactionCount()).isGreaterThanOrEqualTo(7);
        assertThat(result.sanitizedText())
                .doesNotContain("Ramesh Kumar")
                .doesNotContain("ramesh@example.com")
                .doesNotContain("9876543210")
                .doesNotContain("42 MG Road")
                .doesNotContain("560001")
                .doesNotContain("ORD-12345")
                .doesNotContain("4111 2222")
                .doesNotContain("mko_tkn_secret123")
                .doesNotContain("eyJhbGciOiJIUzI1NiJ9")
                .contains("[REDACTED_NAME]")
                .contains("[REDACTED_EMAIL]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_PIN]")
                .contains("[REDACTED_PAYMENT]")
                .contains("[REDACTED_SECRET]")
                .contains("[REDACTED_TOKEN]");
    }

    @Test
    void leavesCleanAgriculturalContextUnchanged() {
        String clean = "Looking for fresh organic tomatoes and millets harvested this week";
        PiiSanitizerService.SanitizationResult result = sanitizer.sanitizeWithReport(clean);

        assertThat(result.clean()).isTrue();
        assertThat(result.redactionCount()).isZero();
        assertThat(result.sanitizedText()).isEqualTo(clean);
    }
}
