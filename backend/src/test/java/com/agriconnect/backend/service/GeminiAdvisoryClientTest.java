package com.agriconnect.backend.service;

import com.agriconnect.backend.service.impl.GeminiAdvisoryClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeminiAdvisoryClientTest {

    @Test
    void sendsKeyViaHeaderNotUrlAndHandlesReadTimeoutsGracefully() throws Exception {
        AtomicReference<String> seenHeaderKey = new AtomicReference<>();
        AtomicReference<String> seenQuery = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        try {
            server.createContext("/v1beta/models/gemini-2.5-flash:generateContent", exchange -> {
                seenHeaderKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
                seenQuery.set(exchange.getRequestURI().getQuery());
                byte[] payload = """
                        {"candidates":[{"content":{"parts":[{"text":"Grounded farm advice"}]}}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, payload.length);
                exchange.getResponseBody().write(payload);
                exchange.close();
            });
            server.createContext("/slow/v1beta/models/gemini-2.5-flash:generateContent", exchange -> {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();

            String baseUrl = "http://localhost:" + server.getAddress().getPort();
            GeminiAdvisoryClient client = new GeminiAdvisoryClient(
                    baseUrl, "gemini-2.5-flash", "secret-gemini-key-test", 1000, 1000);

            Optional<String> ok = client.generateText("Test prompt");
            assertTrue(ok.isPresent());
            assertEquals("Grounded farm advice", ok.get());
            assertEquals("secret-gemini-key-test", seenHeaderKey.get());
            assertNull(seenQuery.get());

            GeminiAdvisoryClient timeoutClient = new GeminiAdvisoryClient(
                    baseUrl + "/slow", "gemini-2.5-flash", "secret-gemini-key-test", 1000, 1000);
            Optional<String> timedOut = timeoutClient.generateText("Test prompt");
            assertFalse(timedOut.isPresent());
        } finally {
            server.stop(0);
        }
    }
}
