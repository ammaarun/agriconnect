package com.agriconnect.backend.service;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.impl.MekoRestMcpClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MekoRestMcpClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void reportsUnconfiguredGracefullyWhenApiKeyIsBlank() {
        MekoRestMcpClient client = new MekoRestMcpClient(objectMapper, "https://mcp.mekodata.ai/mcp", "");

        assertThat(client.isConfigured()).isFalse();
        MekoGateway.MekoConnectionStatus status = client.checkConnection();
        assertThat(status.configured()).isFalse();
        assertThat(status.connected()).isFalse();

        assertThatThrownBy(() -> client.ensureDatapack("test-pack"))
                .isInstanceOf(InvalidStateException.class)
                .hasMessageContaining("app.meko.api-key");
    }

    @Test
    void parsesSseStreamAndNestedOrPlainTextDatapackResponses() throws Exception {
        MekoRestMcpClient client = new MekoRestMcpClient(objectMapper, "https://mcp.mekodata.ai/mcp", "mko_tkn_test");

        String ssePayload = """
                event: message
                data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"progress":1}}

                event: message
                data: {"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"Created datapack 'agriconnect-consumer-c5b07f35' (id: 11111111-2222-3333-4444-555555555555)"}]}}
                """;
        JsonNode rpc = client.parseRpcPayload(ssePayload);
        MekoGateway.MekoDatapackInfo single = client.parseSingleDatapackFromResult(
                rpc.path("result"), "agriconnect-consumer-c5b07f35");
        assertThat(single).isNotNull();
        assertThat(single.id()).isEqualTo("11111111-2222-3333-4444-555555555555");
        assertThat(single.name()).isEqualTo("agriconnect-consumer-c5b07f35");

        JsonNode nestedList = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"data\\":{\\"packs\\":[{\\"datapack_id\\":\\"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee\\",\\"datapack_name\\":\\"agriconnect-farm-12345678\\"}]}}"
                  }]
                }
                """);
        List<MekoGateway.MekoDatapackInfo> packs = client.parseDatapacksFromResult(nestedList);
        assertThat(packs).hasSize(1);
        assertThat(packs.getFirst().id()).isEqualTo("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        assertThat(packs.getFirst().name()).isEqualTo("agriconnect-farm-12345678");

        JsonNode convResponse = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"id\\":\\"99999999-8888-7777-6666-555555555555\\",\\"agent_id\\":\\"agriconnect-agent\\"}"
                  }]
                }
                """);
        assertThat(client.parseFirstUuid(convResponse)).isEqualTo("99999999-8888-7777-6666-555555555555");
    }

    @Test
    void parsesContextSearchAndKnowledgeBaseBucketsCleanly() throws Exception {
        MekoRestMcpClient client = new MekoRestMcpClient(objectMapper, "https://mcp.mekodata.ai/mcp", "mko_tkn_test");

        JsonNode contextSearchResult = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"conversation\\":[{\\"id\\":\\"c-1\\",\\"output\\":\\"Previously recommended fresh millets\\"}],\\"memory\\":[{\\"memory_id\\":\\"m-1\\",\\"memory\\":\\"Organic tomatoes preference noted\\"}],\\"knowledge_base\\":[{\\"document_id\\":\\"kb-1\\",\\"chunk\\":\\"Aggregated Demand: High demand for Organic Fruits across Karnataka\\",\\"match_type\\":\\"hybrid\\"}]}"
                  }]
                }
                """);

        MekoGateway.MekoContextSearchResult parsed = client.parseContextSearchResult(contextSearchResult);
        assertThat(parsed.conversationHits()).hasSize(1);
        assertThat(parsed.memoryHits()).hasSize(1);
        assertThat(parsed.knowledgeBaseHits()).hasSize(1);
        assertThat(parsed.knowledgeBaseHits().getFirst().matchType()).isEqualTo("hybrid");
        assertThat(parsed.allTexts()).hasSize(3);
        assertThat(parsed.allTexts().getFirst()).contains("Aggregated Demand");

        JsonNode kbOnly = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"results\\":[{\\"document_id\\":\\"doc-99\\",\\"content\\":\\"Seasonal demand surge for leafy vegetables\\",\\"match_type\\":\\"semantic\\"}]}"
                  }]
                }
                """);
        List<MekoGateway.MekoContextHit> kbHits = client.parseKnowledgeBaseHits(kbOnly);
        assertThat(kbHits).hasSize(1);
        assertThat(kbHits.getFirst().id()).isEqualTo("doc-99");
        assertThat(kbHits.getFirst().text()).contains("Seasonal demand surge");

        JsonNode emptyConversationList = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"conversations\\":[],\\"datapack_id\\":\\"cd68a915-42d8-4d82-b12f-02b699d56c38\\",\\"has_more\\":false}"
                  }]
                }
                """);
        assertThat(client.parseConversationId(emptyConversationList, "cd68a915-42d8-4d82-b12f-02b699d56c38")).isNull();

        JsonNode mixedAgentList = objectMapper.readTree("""
                {
                  "content": [{
                    "type": "text",
                    "text": "{\\"conversations\\":[{\\"id\\":\\"aaaa1111222233334444555566667777\\",\\"agent_id\\":\\"agriconnect-consumer-assistant\\"},{\\"id\\":\\"bbbb1111222233334444555566667777\\",\\"agent_id\\":\\"agriconnect-farmer-agent\\"}],\\"datapack_id\\":\\"cd68a915-42d8-4d82-b12f-02b699d56c38\\"}"
                  }]
                }
                """);
        assertThat(client.parseConversationId(mixedAgentList, "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-farmer-agent"))
                .isEqualTo("bbbb1111222233334444555566667777");
        assertThat(client.parseConversationId(mixedAgentList, "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-other-agent"))
                .isNull();
    }

    @Test
    void conversationLifecycleCreatesReusesAndRecoversFromExpiredConversationId() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://mcp.mekodata.ai/mcp");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        AtomicInteger createCalls = new AtomicInteger(0);
        AtomicInteger datapackListCalls = new AtomicInteger(0);
        AtomicInteger contextSearchCalls = new AtomicInteger(0);

        server.expect(manyTimes(), requestTo("https://mcp.mekodata.ai/mcp"))
                .andExpect(header("Authorization", "Bearer mko_tkn_test"))
                .andRespond(request -> {
                    String body = request.getBody().toString();
                    if (body.contains("\"method\":\"initialize\"")) {
                        var resp = withSuccess("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"protocolVersion\":\"2024-11-05\"}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                        resp.getHeaders().add("Mcp-Session-Id", "sess-1");
                        return resp;
                    }
                    if (body.contains("\"method\":\"notifications/initialized\"")) {
                        return withSuccess("{}", MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"method\":\"tools/list\"")) {
                        String toolsJson = "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":["
                                + "{\"name\":\"conversation_list\"},"
                                + "{\"name\":\"conversation_create\"},"
                                + "{\"name\":\"datapack_list\"},"
                                + "{\"name\":\"context_search\"}"
                                + "]}}";
                        return withSuccess(toolsJson, MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"conversation_list\"")) {
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"conversations\\\":[],\\\"datapack_id\\\":\\\"cd68a915-42d8-4d82-b12f-02b699d56c38\\\"}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"conversation_create\"")) {
                        int count = createCalls.incrementAndGet();
                        String cid = count == 1
                                ? "c093ba1f05e3a905b8dd5321db16bf2b"
                                : "d194ca2f05e3a905b8dd5321db16bf99";
                        String payload = "{\"jsonrpc\":\"2.0\",\"id\":4,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"id\\\":\\\""
                                + cid + "\\\",\\\"user_id\\\":\\\"6a4e5d87-8c7b-43f2-8abd-c2034f1c8ae2\\\"}\"}]}}";
                        return withSuccess(payload, MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"datapack_list\"")) {
                        datapackListCalls.incrementAndGet();
                        if (!body.contains("c093ba1f05e3a905b8dd5321db16bf2b")) {
                            return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"error\\\":\\\"conversation_id_required\\\",\\\"detail\\\":\\\"Pass conversation_id\\\"}\"}]}}",
                                    MediaType.APPLICATION_JSON).createResponse(request);
                        }
                        String packs = "{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"[{\\\"datapack_id\\\":\\\"cd68a915-42d8-4d82-b12f-02b699d56c38\\\",\\\"datapack_name\\\":\\\"agriconnect-farm-fd9c0875\\\"},{\\\"datapack_id\\\":\\\"0a2c5d13-e487-44c6-86aa-4ddf901659fd\\\",\\\"datapack_name\\\":\\\"agriconnect-consumer-c5b07f35\\\"}]\"}]}}";
                        return withSuccess(packs, MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"context_search\"")) {
                        int attempt = contextSearchCalls.incrementAndGet();
                        if (attempt == 1) {
                            // First attempt sees reused conversation id
                            assertThat(body).contains("c093ba1f05e3a905b8dd5321db16bf2b");
                            return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":6,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"knowledge_base\\\":[{\\\"document_id\\\":\\\"kb-1\\\",\\\"chunk\\\":\\\"Organic tomato demand surge\\\"}]}\"}]}}",
                                    MediaType.APPLICATION_JSON).createResponse(request);
                        }
                        if (attempt == 2) {
                            // Simulate expired conversation id on server -> forces refresh retry
                            return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"error\\\":\\\"conversation_id_required\\\",\\\"detail\\\":\\\"Expired stored chat\\\"}\"}]}}",
                                    MediaType.APPLICATION_JSON).createResponse(request);
                        }
                        // Retry succeeds with freshly created conversation id
                        assertThat(body).contains("d194ca2f05e3a905b8dd5321db16bf99");
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":8,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"knowledge_base\\\":[{\\\"document_id\\\":\\\"kb-2\\\",\\\"chunk\\\":\\\"Recovered search hit\\\"}]}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    throw new AssertionError("Unexpected MCP body: " + body);
                });

        MekoRestMcpClient client = new MekoRestMcpClient(
                objectMapper,
                builder.build(),
                "https://mcp.mekodata.ai/mcp",
                "mko_tkn_test",
                "0a2c5d13-e487-44c6-86aa-4ddf901659fd",
                "cd68a915-42d8-4d82-b12f-02b699d56c38");

        // 1. checkConnection creates 32-hex conversation id and propagates it to datapack_list
        MekoGateway.MekoConnectionStatus status = client.checkConnection();
        assertThat(status.connected()).isTrue();
        assertThat(status.datapackCount()).isEqualTo(2);
        assertThat(createCalls.get()).isEqualTo(1);
        assertThat(datapackListCalls.get()).isEqualTo(1);

        // 2. Reuse for same (datapackId, agentId) without calling conversation_create again
        MekoGateway.MekoContextSearchResult reusedSearch = client.contextSearch(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-agent", "tomatoes", "auto", 3);
        assertThat(reusedSearch.knowledgeBaseHits()).hasSize(1);
        assertThat(createCalls.get()).isEqualTo(1);

        // 3. Expired conversation id on next call automatically refreshes conversation_id and retries
        MekoGateway.MekoContextSearchResult recoveredSearch = client.contextSearch(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-agent", "millets", "auto", 3);
        assertThat(recoveredSearch.knowledgeBaseHits().getFirst().text()).contains("Recovered search hit");
        assertThat(createCalls.get()).isEqualTo(2);
    }

    @Test
    void supportsTrackedMemoryAddListUpdateDeleteAndKbDocumentDeleteWithConversationPropagation() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://mcp.mekodata.ai/mcp");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        AtomicInteger deleteKbCalls = new AtomicInteger(0);

        server.expect(manyTimes(), requestTo("https://mcp.mekodata.ai/mcp"))
                .andExpect(header("Authorization", "Bearer mko_tkn_test"))
                .andRespond(request -> {
                    String body = request.getBody().toString();
                    if (body.contains("\"method\":\"initialize\"")) {
                        var resp = withSuccess("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"protocolVersion\":\"2024-11-05\"}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                        resp.getHeaders().add("Mcp-Session-Id", "sess-lc");
                        return resp;
                    }
                    if (body.contains("\"method\":\"notifications/initialized\"")) {
                        return withSuccess("{}", MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"method\":\"tools/list\"")) {
                        String toolsJson = "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":["
                                + "{\"name\":\"conversation_create\"},"
                                + "{\"name\":\"memory_add\"},"
                                + "{\"name\":\"memory_get_all\"},"
                                + "{\"name\":\"memory_update\"},"
                                + "{\"name\":\"memory_delete_by_id\"},"
                                + "{\"name\":\"knowledgebase_delete_document\"}"
                                + "]}}";
                        return withSuccess(toolsJson, MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"conversation_create\"")) {
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"id\\\":\\\"e1112222333344445555666677778888\\\"}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"memory_add\"")) {
                        assertThat(body).contains("conv-preferred-001");
                        assertThat(body).contains("farm-abc");
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":4,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"memory_id\\\":\\\"mem-101\\\"}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"memory_update\"")) {
                        assertThat(body).contains("mem-101");
                        assertThat(body).contains("Updated learning text");
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"memory_id\\\":\\\"mem-101\\\",\\\"status\\\":\\\"updated\\\"}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"memory_get_all\"")) {
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":6,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"memories\\\":[{\\\"memory_id\\\":\\\"mem-101\\\",\\\"text\\\":\\\"Updated learning text\\\"}]}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"memory_delete_by_id\"")) {
                        if (body.contains("mem-missing")) {
                            return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"error\\\":\\\"not_found\\\",\\\"detail\\\":\\\"Memory not found\\\"}\"}]}}",
                                    MediaType.APPLICATION_JSON).createResponse(request);
                        }
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":8,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"deleted\\\":true}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    if (body.contains("\"name\":\"knowledgebase_delete_document\"")) {
                        int n = deleteKbCalls.incrementAndGet();
                        if (n == 1) {
                            // First attempt sees stale preferred conversation id -> refreshes conversation_id cleanly
                            assertThat(body).contains("conv-stale-999");
                            return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":9,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"error\\\":\\\"conversation_not_found\\\",\\\"detail\\\":\\\"Stored chat expired\\\"}\"}]}}",
                                    MediaType.APPLICATION_JSON).createResponse(request);
                        }
                        assertThat(body).contains("e1112222333344445555666677778888");
                        assertThat(body).contains("doc-555");
                        return withSuccess("{\"jsonrpc\":\"2.0\",\"id\":10,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"deleted\\\":true}\"}]}}",
                                MediaType.APPLICATION_JSON).createResponse(request);
                    }
                    throw new AssertionError("Unexpected MCP body: " + body);
                });

        MekoRestMcpClient client = new MekoRestMcpClient(
                objectMapper,
                builder.build(),
                "https://mcp.mekodata.ai/mcp",
                "mko_tkn_test",
                "0a2c5d13-e487-44c6-86aa-4ddf901659fd",
                "cd68a915-42d8-4d82-b12f-02b699d56c38");

        var added = client.addMemoryTracked(
                "cd68a915-42d8-4d82-b12f-02b699d56c38",
                "farm-abc",
                "conv-preferred-001",
                "Initial plan",
                java.util.Map.of("schemaVersion", "2.0"));
        assertThat(added.memoryId()).isEqualTo("mem-101");
        assertThat(added.conversationId()).isEqualTo("conv-preferred-001");

        var updated = client.updateMemory(
                "cd68a915-42d8-4d82-b12f-02b699d56c38",
                "farm-abc",
                "conv-preferred-001",
                "mem-101",
                "Updated learning text");
        assertThat(updated.memoryId()).isEqualTo("mem-101");

        var all = client.listMemories(
                "cd68a915-42d8-4d82-b12f-02b699d56c38",
                "farm-abc",
                "conv-preferred-001",
                1, 20);
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().id()).isEqualTo("mem-101");

        var delOk = client.deleteMemory(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "farm-abc", "conv-preferred-001", "mem-101");
        assertThat(delOk.deleted()).isTrue();
        assertThat(delOk.state()).isEqualTo("DELETED");

        var delMissing = client.deleteMemory(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "farm-abc", "conv-preferred-001", "mem-missing");
        assertThat(delMissing.deleted()).isFalse();
        assertThat(delMissing.alreadyAbsent()).isTrue();
        assertThat(delMissing.state()).isEqualTo("ALREADY_ABSENT");

        var delKbRecovered = client.deleteKnowledgeBaseDocument(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-context-bridge", "conv-stale-999", "doc-555");
        assertThat(delKbRecovered.deleted()).isTrue();
        assertThat(delKbRecovered.conversationId()).isEqualTo("e1112222333344445555666677778888");
        assertThat(deleteKbCalls.get()).isEqualTo(2);
    }

    @Test
    void enforcesConfiguredReadTimeoutWithoutExposingCredentials() throws Exception {
        HttpServer slowServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slowServer.createContext("/mcp", exchange -> {
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(600);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] out = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        slowServer.start();
        try {
            String secretToken = "mko_tkn_super_secret_do_not_leak";
            String baseUrl = "http://127.0.0.1:" + slowServer.getAddress().getPort() + "/mcp";
            MekoRestMcpClient client = new MekoRestMcpClient(objectMapper, baseUrl, secretToken, 500L, 150L);

            assertThatThrownBy(() -> client.addMemoryTracked("dp-1", "farm-1", "conv-1", "test note", null))
                    .isInstanceOf(InvalidStateException.class)
                    .hasMessage("Meko MCP request timed out")
                    .hasMessageNotContaining(secretToken);

            MekoGateway.MekoConnectionStatus status = client.checkConnection();
            assertThat(status.configured()).isTrue();
            assertThat(status.connected()).isFalse();
            assertThat(status.message()).contains("timed out").doesNotContain(secretToken);
        } finally {
            slowServer.stop(0);
        }
    }
}
