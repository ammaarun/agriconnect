package com.agriconnect.backend.service;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.impl.MekoRestMcpClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
}
