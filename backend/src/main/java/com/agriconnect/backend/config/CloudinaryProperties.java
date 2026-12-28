package com.agriconnect.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@ConfigurationProperties(prefix = "app.storage.cloudinary")
public class CloudinaryProperties {

    private String cloudName = "";
    private String apiKey = "";
    private String apiSecret = "";
    private String folder = "agriconnect/products";
    private String uploadBaseUrl = "https://api.cloudinary.com";
    private long connectTimeoutMs = 5000L;
    private long requestTimeoutMs = 15000L;

    public String getCloudName() {
        return cloudName;
    }

    public void setCloudName(String cloudName) {
        this.cloudName = cloudName == null ? "" : cloudName.trim();
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public String getApiSecret() {
        return apiSecret;
    }

    public void setApiSecret(String apiSecret) {
        this.apiSecret = apiSecret == null ? "" : apiSecret.trim();
    }

    public String getFolder() {
        return folder;
    }

    public void setFolder(String folder) {
        this.folder = folder == null ? "" : folder.trim();
    }

    public String getUploadBaseUrl() {
        return uploadBaseUrl;
    }

    public void setUploadBaseUrl(String uploadBaseUrl) {
        this.uploadBaseUrl = uploadBaseUrl == null ? "" : uploadBaseUrl.trim();
    }

    public long getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public long getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    public void setRequestTimeoutMs(long requestTimeoutMs) {
        this.requestTimeoutMs = requestTimeoutMs;
    }

    public void validateConfigured() {
        List<String> missingOrInvalid = new ArrayList<>();
        if (cloudName == null || cloudName.isBlank()) {
            missingOrInvalid.add("CLOUDINARY_CLOUD_NAME");
        }
        if (apiKey == null || apiKey.isBlank()) {
            missingOrInvalid.add("CLOUDINARY_API_KEY");
        }
        if (apiSecret == null || apiSecret.isBlank()) {
            missingOrInvalid.add("CLOUDINARY_API_SECRET");
        }
        if (uploadBaseUrl == null || uploadBaseUrl.isBlank()) {
            missingOrInvalid.add("app.storage.cloudinary.upload-base-url");
        }
        if (connectTimeoutMs <= 0) {
            missingOrInvalid.add("app.storage.cloudinary.connect-timeout-ms");
        }
        if (requestTimeoutMs <= 0) {
            missingOrInvalid.add("app.storage.cloudinary.request-timeout-ms");
        }
        if (!missingOrInvalid.isEmpty()) {
            throw new IllegalStateException(
                    "Cloudinary storage is enabled (app.storage.provider=cloudinary) but required configuration is incomplete: "
                            + String.join(", ", missingOrInvalid));
        }
    }

    public String resolveProductFolder(UUID productId) {
        String normalizedBase = normalizeFolderPath(folder);
        if (normalizedBase.isEmpty()) {
            normalizedBase = "agriconnect/products";
        }
        return productId != null ? normalizedBase + "/" + productId : normalizedBase;
    }

    private String normalizeFolderPath(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim().replace('\\', '/');
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    @Override
    public String toString() {
        return "CloudinaryProperties{"
                + "cloudNameConfigured=" + (cloudName != null && !cloudName.isBlank())
                + ", apiKeyConfigured=" + (apiKey != null && !apiKey.isBlank())
                + ", apiSecretConfigured=" + (apiSecret != null && !apiSecret.isBlank())
                + ", folder='" + normalizeFolderPath(folder) + '\''
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", requestTimeoutMs=" + requestTimeoutMs
                + '}';
    }
}
