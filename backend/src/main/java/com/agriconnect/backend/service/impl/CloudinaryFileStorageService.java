package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.config.CloudinaryProperties;
import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.exception.ExternalStorageException;
import com.agriconnect.backend.service.FileStorageService.StoredProductImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class CloudinaryFileStorageService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryFileStorageService.class);

    private final CloudinaryProperties properties;
    private final ProductImageFileValidator fileValidator;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public CloudinaryFileStorageService(CloudinaryProperties properties,
                                        ProductImageFileValidator fileValidator,
                                        ObjectMapper objectMapper) {
        this.properties = properties;
        this.fileValidator = fileValidator;
        this.objectMapper = objectMapper;
        long connectTimeoutMs = Math.max(properties.getConnectTimeoutMs(), 1L);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
    }

    public StoredProductImage storeProductImage(MultipartFile file, UUID productId) {
        ProductImageFileValidator.ValidatedImage validated = fileValidator.validate(file);
        properties.validateConfigured();

        String assetId = UUID.randomUUID().toString();
        String safeFilename = assetId + "." + validated.extension();
        String folder = properties.resolveProductFolder(productId);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        TreeMap<String, String> signedParams = new TreeMap<>();
        signedParams.put("folder", folder);
        signedParams.put("overwrite", "false");
        signedParams.put("public_id", assetId);
        signedParams.put("timestamp", timestamp);

        String signature = signParameters(signedParams, properties.getApiSecret());

        Map<String, String> formFields = new LinkedHashMap<>();
        formFields.put("api_key", properties.getApiKey());
        formFields.put("folder", folder);
        formFields.put("overwrite", "false");
        formFields.put("public_id", assetId);
        formFields.put("timestamp", timestamp);
        formFields.put("signature", signature);

        String boundary = "----AgriConnectBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartBody(
                boundary,
                formFields,
                safeFilename,
                validated.mediaType().toString(),
                validated.bytes());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(buildEndpointUri("/image/upload"))
                .timeout(Duration.ofMillis(properties.getRequestTimeoutMs()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                .build();

        HttpResponse<String> response = sendRequest(request, "upload", productId != null ? productId.toString() : "none");
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.error("Cloudinary upload rejected with status={} productId={}", response.statusCode(), productId);
            throw new ExternalStorageException("Failed to upload image to storage provider.");
        }

        JsonNode body = parseJson(response.body(), "upload");
        String secureUrl = body.path("secure_url").asString("").trim();
        String publicId = body.path("public_id").asString("").trim();
        if (secureUrl.isEmpty()
                || (!secureUrl.startsWith("https://") && !secureUrl.startsWith("http://"))
                || publicId.isEmpty()) {
            log.error("Cloudinary upload response missing required fields productId={}", productId);
            throw new ExternalStorageException("Image storage provider returned an incomplete response.");
        }

        log.info("Uploaded product image to Cloudinary productId={}, storageKey={}", productId, publicId);
        return new StoredProductImage(secureUrl, ImageStorageProvider.CLOUDINARY, publicId);
    }

    public void deleteByPublicId(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            log.error("Cannot delete Cloudinary product image because storageKey is missing");
            throw new ExternalStorageException("Cannot delete image: storage key is missing.");
        }
        properties.validateConfigured();

        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        TreeMap<String, String> signedParams = new TreeMap<>();
        signedParams.put("invalidate", "true");
        signedParams.put("public_id", storageKey);
        signedParams.put("timestamp", timestamp);

        String signature = signParameters(signedParams, properties.getApiSecret());

        Map<String, String> formParams = new LinkedHashMap<>();
        formParams.put("public_id", storageKey);
        formParams.put("invalidate", "true");
        formParams.put("timestamp", timestamp);
        formParams.put("api_key", properties.getApiKey());
        formParams.put("signature", signature);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(buildEndpointUri("/image/destroy"))
                .timeout(Duration.ofMillis(properties.getRequestTimeoutMs()))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encodeFormBody(formParams)))
                .build();

        HttpResponse<String> response = sendRequest(request, "destroy", storageKey);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.error("Cloudinary destroy failed with status={} storageKey={}", response.statusCode(), storageKey);
            throw new ExternalStorageException("Failed to delete image from storage provider.");
        }

        JsonNode body = parseJson(response.body(), "destroy");
        String result = body.path("result").asString("").trim();
        if ("ok".equals(result)) {
            log.info("Deleted Cloudinary product image storageKey={}", storageKey);
            return;
        }
        if ("not found".equals(result)) {
            log.warn("Cloudinary product image was already absent storageKey={}", storageKey);
            return;
        }

        log.error("Cloudinary destroy returned unexpected result='{}' storageKey={}", result, storageKey);
        throw new ExternalStorageException("Image deletion was not confirmed by storage provider.");
    }

    String signParameters(Map<String, String> sortedParams, String apiSecret) {
        StringBuilder canonical = new StringBuilder();
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            if (!canonical.isEmpty()) {
                canonical.append('&');
            }
            canonical.append(entry.getKey()).append('=').append(entry.getValue());
        }
        canonical.append(apiSecret);
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 algorithm is not available", ex);
        }
    }

    private URI buildEndpointUri(String suffix) {
        String baseUrl = properties.getUploadBaseUrl();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String encodedCloud = URLEncoder.encode(properties.getCloudName(), StandardCharsets.UTF_8);
        return URI.create(baseUrl + "/v1_1/" + encodedCloud + suffix);
    }

    private HttpResponse<String> sendRequest(HttpRequest request, String operation, String targetRef) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException ex) {
            log.error("Cloudinary {} timed out target={} timeoutMs={}",
                    operation, targetRef, properties.getRequestTimeoutMs());
            throw new ExternalStorageException("Image storage request timed out. Please try again.", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Cloudinary {} interrupted target={}", operation, targetRef);
            throw new ExternalStorageException("Image storage request was interrupted.", ex);
        } catch (IOException ex) {
            log.error("Cloudinary {} I/O failure target={}", operation, targetRef);
            throw new ExternalStorageException("Image storage service is temporarily unavailable.", ex);
        }
    }

    private JsonNode parseJson(String rawBody, String operation) {
        try {
            return objectMapper.readTree(rawBody == null ? "" : rawBody);
        } catch (JacksonException ex) {
            log.error("Cloudinary {} returned unreadable JSON response", operation);
            throw new ExternalStorageException("Invalid response received from image storage provider.", ex);
        }
    }

    private byte[] buildMultipartBody(String boundary,
                                      Map<String, String> fields,
                                      String safeFilename,
                                      String fileContentType,
                                      byte[] fileBytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            writeAscii(out, "--" + boundary + "\r\n");
            writeAscii(out, "Content-Disposition: form-data; name=\"" + entry.getKey() + "\"\r\n\r\n");
            writeUtf8(out, entry.getValue());
            writeAscii(out, "\r\n");
        }
        writeAscii(out, "--" + boundary + "\r\n");
        writeAscii(out, "Content-Disposition: form-data; name=\"file\"; filename=\"" + safeFilename + "\"\r\n");
        writeAscii(out, "Content-Type: " + fileContentType + "\r\n\r\n");
        out.writeBytes(fileBytes);
        writeAscii(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private String encodeFormBody(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            sb.append('=');
            sb.append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }

    private void writeUtf8(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }
}
