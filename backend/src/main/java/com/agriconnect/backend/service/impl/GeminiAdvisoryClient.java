package com.agriconnect.backend.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GeminiAdvisoryClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiAdvisoryClient.class);
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 5_000L;
    private static final long DEFAULT_READ_TIMEOUT_MS = 15_000L;

    private final RestClient restClient;
    private final String model;
    private final String apiKey;

    public GeminiAdvisoryClient(String baseUrl, String model, String apiKey) {
        this(baseUrl, model, apiKey, DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_READ_TIMEOUT_MS);
    }

    @Autowired
    public GeminiAdvisoryClient(
            @Value("${app.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${app.gemini.model:gemini-2.5-flash}") String model,
            @Value("${app.gemini.api-key:}") String apiKey,
            @Value("${app.gemini.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${app.gemini.read-timeout-ms:15000}") long readTimeoutMs) {
        long safeConnect = Math.max(500L, connectTimeoutMs);
        long safeRead = Math.max(1_000L, readTimeoutMs);
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(safeConnect))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(safeRead));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.model = model;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    public Optional<String> generateText(String prompt) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of(
                            "parts", List.of(Map.of("text", prompt)))));

            JsonNode response = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response != null) {
                JsonNode textNode = response.path("candidates").path(0)
                        .path("content").path("parts").path(0).path("text");
                String text = textNode.asString("").trim();
                if (!text.isBlank()) {
                    return Optional.of(text);
                }
            }
        } catch (Exception ex) {
            log.warn("Gemini advisory call failed ({}), falling back to context-grounded synthesis",
                    ex.getClass().getSimpleName());
        }
        return Optional.empty();
    }
}
