package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.ContextIdentityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Generates non-predictable HMAC-SHA256 farmer agent scope keys so raw user/farmer UUIDs
 * are never exposed or trivially brute-forced inside shared Meko datapacks.
 */
@Service
public class ContextIdentityServiceImpl implements ContextIdentityService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SUBKEY_DOMAIN = "agriconnect:meko:context-hmac:v1";

    private final byte[] hmacKeyBytes;

    @Autowired
    public ContextIdentityServiceImpl(
            @Value("${app.meko.context-hmac-secret:}") String configuredContextSecret,
            @Value("${app.jwt.secret}") String jwtSecretBase64) {
        this.hmacKeyBytes = resolveKeyBytes(configuredContextSecret, jwtSecretBase64);
    }

    public ContextIdentityServiceImpl(String rawHmacSecret) {
        if (rawHmacSecret == null || rawHmacSecret.isBlank()) {
            throw new IllegalArgumentException("Context HMAC secret must not be blank");
        }
        this.hmacKeyBytes = sha256Bytes(rawHmacSecret.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String deriveFarmerAgentKey(UUID farmerUserId, int rotationNonce) {
        if (farmerUserId == null) {
            throw new IllegalArgumentException("farmerUserId is required");
        }
        int safeNonce = Math.max(1, rotationNonce);
        String payload = "farmer:" + farmerUserId + ":nonce:" + safeNonce;
        byte[] digest = hmacSha256(hmacKeyBytes, payload.getBytes(StandardCharsets.UTF_8));
        String hex = HexFormat.of().formatHex(digest);
        return "farm-" + hex.substring(0, 16);
    }

    @Override
    public String sha256Hex(String content) {
        byte[] bytes = (content != null ? content : "").getBytes(StandardCharsets.UTF_8);
        return HexFormat.of().formatHex(sha256Bytes(bytes));
    }

    private byte[] resolveKeyBytes(String configuredContextSecret, String jwtSecretBase64) {
        if (configuredContextSecret != null && !configuredContextSecret.isBlank()) {
            return sha256Bytes(configuredContextSecret.trim().getBytes(StandardCharsets.UTF_8));
        }
        byte[] jwtBytes = Base64.getDecoder().decode(jwtSecretBase64);
        return hmacSha256(jwtBytes, SUBKEY_DOMAIN.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] hmacSha256(byte[] key, byte[] message) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            return mac.doFinal(message);
        } catch (Exception ex) {
            throw new InvalidStateException("Failed computing HMAC context identifier: " + ex.getMessage());
        }
    }

    private byte[] sha256Bytes(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (Exception ex) {
            throw new InvalidStateException("SHA-256 unavailable: " + ex.getMessage());
        }
    }
}
