package com.agriconnect.backend.service;

import com.agriconnect.backend.service.impl.ContextIdentityServiceImpl;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ContextIdentityServiceTest {

    @Test
    void farmerAgentKeyUsesHmacSha256AndIsNotPredictableFromRawSha256() throws Exception {
        ContextIdentityServiceImpl serviceA = new ContextIdentityServiceImpl("test-hmac-secret-alpha");
        ContextIdentityServiceImpl serviceB = new ContextIdentityServiceImpl("test-hmac-secret-beta");

        UUID farmerId = UUID.fromString("aaaaaaaa-1111-2222-3333-444444444444");
        UUID otherFarmerId = UUID.fromString("bbbbbbbb-1111-2222-3333-444444444444");

        String keyA1 = serviceA.deriveFarmerAgentKey(farmerId, 1);
        String keyA1Repeat = serviceA.deriveFarmerAgentKey(farmerId, 1);
        String keyA2Rotated = serviceA.deriveFarmerAgentKey(farmerId, 2);
        String keyOtherFarmer = serviceA.deriveFarmerAgentKey(otherFarmerId, 1);
        String keyDifferentSecret = serviceB.deriveFarmerAgentKey(farmerId, 1);

        String rawShaPrefix = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256")
                        .digest(farmerId.toString().getBytes(StandardCharsets.UTF_8))).substring(0, 16);

        assertThat(keyA1).startsWith("farm-").hasSize(21);
        assertThat(keyA1).isEqualTo(keyA1Repeat);
        assertThat(keyA1).doesNotContain(rawShaPrefix);
        assertThat(keyA1).doesNotContain("aaaaaaaa");
        assertThat(keyA1).isNotEqualTo(keyA2Rotated);
        assertThat(keyA1).isNotEqualTo(keyOtherFarmer);
        assertThat(keyA1).isNotEqualTo(keyDifferentSecret);
    }
}
