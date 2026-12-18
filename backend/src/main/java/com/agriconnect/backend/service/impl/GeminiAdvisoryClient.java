package com.agriconnect.backend.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GeminiAdvisoryClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiAdvisoryClient.class);

    private final RestClient restClient;
    private final String model;
    private final String apiKey;

    public GeminiAdvisoryClient(
            @Value("${app.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${app.gemini.model:gemini-2.5-flash}") String model,
            @Value("${app.gemini.api-key:}") String apiKey) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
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
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1beta/models/{model}:generateContent")
                            .queryParam("key", apiKey)
                            .build(model))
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
            log.warn("Gemini advisory call failed (falling back to context-grounded synthesis): {}", ex.getMessage());
        }
        return Optional.empty();
    }
}
