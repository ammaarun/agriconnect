package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.MekoGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MekoRestMcpClient implements MekoGateway {

    private static final Logger log = LoggerFactory.getLogger(MekoRestMcpClient.class);
    private static final String MCP_ACCEPT = "application/json, text/event-stream";
    private static final String DEFAULT_AGENT_ID = "agriconnect-agent";
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String mcpUrl;
    private final String apiKey;
    private final AtomicLong requestSequence = new AtomicLong(1);
    private final Map<String, String> conversationCache = new ConcurrentHashMap<>();

    private record McpSession(String sessionId, List<String> toolNames) {
    }

    public MekoRestMcpClient(
            ObjectMapper objectMapper,
            @Value("${app.meko.mcp-url:https://mcp.mekodata.ai/mcp}") String mcpUrl,
            @Value("${app.meko.api-key:}") String apiKey) {
        this.objectMapper = objectMapper;
        this.mcpUrl = mcpUrl;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.restClient = RestClient.builder().baseUrl(mcpUrl).build();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public MekoConnectionStatus checkConnection() {
        if (!isConfigured()) {
            return new MekoConnectionStatus(
                    false, false, mcpUrl, 0, 0,
                    "Meko API key is not configured in application-local.properties");
        }
        try {
            McpSession session = initializeSession();
            String convId = ensureConversationId(session, null, DEFAULT_AGENT_ID, "AgriConnect Connection Check");
            Map<String, Object> listArgs = new LinkedHashMap<>();
            if (convId != null && !convId.isBlank()) {
                listArgs.put("conversation_id", convId);
            }
            String listTool = resolveToolName(session, "datapack_list", "datapack_search");
            JsonNode datapacksNode = callTool(session, listTool, listArgs);
            List<MekoDatapackInfo> datapacks = parseDatapacksFromResult(datapacksNode);
            return new MekoConnectionStatus(
                    true,
                    true,
                    mcpUrl,
                    datapacks.size(),
                    session.toolNames().size(),
                    "Connected to Meko Universal Context Engine via Streamable HTTP MCP");
        } catch (Exception ex) {
            log.warn("Meko connection check failed: {}", ex.getMessage());
            return new MekoConnectionStatus(true, false, mcpUrl, 0, 0, ex.getMessage());
        }
    }

    @Override
    public MekoDatapackInfo ensureDatapack(String preferredName) {
        assertConfigured();
        McpSession session = initializeSession();
        log.info("Meko MCP session ready with {} tools: {}", session.toolNames().size(), session.toolNames());

        String convId = ensureConversationId(session, null, DEFAULT_AGENT_ID,
                "Provision datapack " + preferredName);
        Map<String, Object> listArgs = new LinkedHashMap<>();
        if (convId != null && !convId.isBlank()) {
            listArgs.put("conversation_id", convId);
        }

        String listTool = resolveToolName(session, "datapack_list", "datapack_search");
        JsonNode listResult = callTool(session, listTool, listArgs);
        log.info("Meko {} raw response: {}", listTool, truncateForLog(extractCombinedText(listResult)));

        List<MekoDatapackInfo> existing = parseDatapacksFromResult(listResult);
        for (MekoDatapackInfo info : existing) {
            if (preferredName.equalsIgnoreCase(info.name())) {
                return info;
            }
        }

        Map<String, Object> createArgs = new LinkedHashMap<>();
        createArgs.put("name", preferredName);
        if (convId != null && !convId.isBlank()) {
            createArgs.put("conversation_id", convId);
        }

        JsonNode created = callTool(session, "datapack_create", createArgs);
        String createdRawText = extractCombinedText(created);
        log.info("Meko datapack_create raw response: {}", truncateForLog(createdRawText));

        MekoDatapackInfo createdInfo = parseSingleDatapackFromResult(created, preferredName);
        if (createdInfo != null && createdInfo.id() != null && !createdInfo.id().isBlank()) {
            return createdInfo;
        }

        JsonNode refreshedResult = callTool(session, listTool, listArgs);
        log.info("Meko {} refresh raw response: {}", listTool, truncateForLog(extractCombinedText(refreshedResult)));

        List<MekoDatapackInfo> refreshed = parseDatapacksFromResult(refreshedResult);
        return refreshed.stream()
                .filter(dp -> preferredName.equalsIgnoreCase(dp.name()))
                .findFirst()
                .orElseThrow(() -> new InvalidStateException(
                        "Meko did not return an ID for datapack " + preferredName
                                + ". Raw response: " + truncateForLog(createdRawText)));
    }

    @Override
    public List<MekoMemoryHit> searchMemories(String datapackId, String agentId, String query) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String convId = ensureConversationId(session, datapackId, effectiveAgent, "Memory search");

        Map<String, Object> args = new LinkedHashMap<>();
        args.put("query", query);
        if (datapackId != null && !datapackId.isBlank()) {
            args.put("datapack_id", datapackId);
        }
        args.put("agent_id", effectiveAgent);
        if (convId != null && !convId.isBlank()) {
            args.put("conversation_id", convId);
        }

        JsonNode result = callTool(session, "memory_search", args);
        return parseMemoriesFromResult(result);
    }

    @Override
    public String addMemory(String datapackId, String agentId, String text, Map<String, Object> metadata) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String convId = ensureConversationId(session, datapackId, effectiveAgent, "Memory update");

        Map<String, Object> args = new LinkedHashMap<>();
        args.put("text", text);
        if (datapackId != null && !datapackId.isBlank()) {
            args.put("datapack_id", datapackId);
        }
        args.put("agent_id", effectiveAgent);
        if (convId != null && !convId.isBlank()) {
            args.put("conversation_id", convId);
        }
        if (metadata != null && !metadata.isEmpty()) {
            try {
                args.put("metadata", objectMapper.writeValueAsString(metadata));
            } catch (Exception ex) {
                log.debug("Skipping metadata serialization: {}", ex.getMessage());
            }
        }

        JsonNode result = callTool(session, "memory_add", args);
        return extractCombinedText(result);
    }

    @Override
    public void recordTrace(String datapackId, String agentId, String title, String inputSummary, String outputSummary) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String convId = ensureConversationId(session, datapackId, effectiveAgent, title);

        if (convId != null && !convId.isBlank() && session.toolNames().contains("conversation_add_message")) {
            try {
                Map<String, Object> msgArgs = new LinkedHashMap<>();
                msgArgs.put("conversation_id", convId);
                msgArgs.put("role", "assistant");
                msgArgs.put("content", "[" + effectiveAgent + " | " + title + "]\nInput: "
                        + inputSummary + "\nDecision: " + outputSummary);
                if (datapackId != null && !datapackId.isBlank()) {
                    msgArgs.put("datapack_id", datapackId);
                }
                callTool(session, "conversation_add_message", msgArgs);
            } catch (Exception ex) {
                log.debug("conversation_add_message trace skipped: {}", ex.getMessage());
            }
        }

        if (session.toolNames().contains("artifact_put")) {
            try {
                Map<String, Object> args = new LinkedHashMap<>();
                args.put("datapack_id", datapackId);
                if (convId != null && !convId.isBlank()) {
                    args.put("conversation_id", convId);
                }
                args.put("name", title.replaceAll("[^A-Za-z0-9._-]", "-").toLowerCase() + ".md");
                args.put("content", "# " + title + "\n\n- **Agent:** " + effectiveAgent
                        + "\n- **Input:** " + inputSummary
                        + "\n- **Decision Output:** " + outputSummary);
                callTool(session, "artifact_put", args);
                return;
            } catch (Exception ex) {
                log.debug("artifact_put trace fallback to memory_add: {}", ex.getMessage());
            }
        }

        addMemory(datapackId, effectiveAgent,
                "[Decision Trace: " + title + "] " + inputSummary + " => " + outputSummary,
                Map.of("kind", "decision_trace", "title", title));
    }

    public JsonNode parseRpcPayload(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return objectMapper.createObjectNode();
        }
        String trimmed = rawBody.trim();
        try {
            if (trimmed.startsWith("{")) {
                return objectMapper.readTree(trimmed);
            }
            JsonNode preferredResponse = null;
            JsonNode fallbackJson = null;
            for (String line : trimmed.split("\\r?\\n")) {
                String clean = line.trim();
                if (clean.startsWith("data:")) {
                    String candidate = clean.substring(5).trim();
                    if (candidate.startsWith("{")) {
                        JsonNode node = objectMapper.readTree(candidate);
                        fallbackJson = node;
                        if (node.has("result") || node.has("error")) {
                            preferredResponse = node;
                        }
                    }
                }
            }
            if (preferredResponse != null) {
                return preferredResponse;
            }
            return fallbackJson != null ? fallbackJson : objectMapper.createObjectNode();
        } catch (Exception ex) {
            throw new InvalidStateException("Could not parse Meko MCP response: " + ex.getMessage());
        }
    }

    public List<MekoDatapackInfo> parseDatapacksFromResult(JsonNode result) {
        List<MekoDatapackInfo> found = new ArrayList<>();
        JsonNode root = unwrapToolResultJson(result);
        collectDatapacksRecursively(root, found);

        if (found.isEmpty()) {
            String rawText = extractCombinedText(result);
            for (String line : rawText.split("\\r?\\n")) {
                Matcher uuidMatcher = UUID_PATTERN.matcher(line);
                if (uuidMatcher.find()) {
                    String id = uuidMatcher.group();
                    String cleaned = line.replace(id, "")
                            .replaceAll("[`*\\[\\](){}:|,]+", " ")
                            .replaceAll("\\s+", " ")
                            .trim();
                    cleaned = cleaned.replaceFirst("^(?i)(id|name|datapack)\\s*", "").trim();
                    if (!cleaned.isBlank()) {
                        found.add(new MekoDatapackInfo(id, cleaned));
                    }
                }
            }
        }
        return found;
    }

    public MekoDatapackInfo parseSingleDatapackFromResult(JsonNode result, String expectedName) {
        List<MekoDatapackInfo> candidates = parseDatapacksFromResult(result);
        for (MekoDatapackInfo info : candidates) {
            if (expectedName.equalsIgnoreCase(info.name())) {
                return info;
            }
        }
        if (!candidates.isEmpty() && candidates.getFirst().id() != null) {
            return new MekoDatapackInfo(candidates.getFirst().id(), expectedName);
        }

        String rawText = extractCombinedText(result);
        Matcher uuidMatcher = UUID_PATTERN.matcher(rawText);
        if (uuidMatcher.find()) {
            return new MekoDatapackInfo(uuidMatcher.group(), expectedName);
        }
        return null;
    }

    public List<MekoMemoryHit> parseMemoriesFromResult(JsonNode result) {
        JsonNode root = unwrapToolResultJson(result);
        List<MekoMemoryHit> hits = new ArrayList<>();
        collectMemoriesRecursively(root, hits);

        if (hits.isEmpty()) {
            String raw = extractCombinedText(result);
            if (!raw.isBlank()
                    && !raw.equals("[]")
                    && !raw.equals("{}")
                    && !raw.toLowerCase().contains("no memories")) {
                hits.add(new MekoMemoryHit(UUID.randomUUID().toString(), raw));
            }
        }
        return hits;
    }

    public String parseFirstUuid(JsonNode result) {
        JsonNode unwrapped = unwrapToolResultJson(result);
        String explicit = findUuidInNode(unwrapped);
        if (explicit != null) {
            return explicit;
        }
        Matcher matcher = UUID_PATTERN.matcher(extractCombinedText(result));
        return matcher.find() ? matcher.group() : null;
    }

    private String ensureConversationId(McpSession session, String datapackId, String agentId, String title) {
        String cacheKey = (datapackId != null ? datapackId : "bootstrap") + "::" + agentId;
        String cached = conversationCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        // First try listing an existing conversation if datapackId is present
        if (session.toolNames().contains("conversation_list")) {
            try {
                Map<String, Object> listArgs = new LinkedHashMap<>();
                if (datapackId != null && !datapackId.isBlank()) {
                    listArgs.put("datapack_id", datapackId);
                }
                listArgs.put("agent_id", agentId);
                JsonNode existing = callTool(session, "conversation_list", listArgs);
                String existingId = parseFirstUuid(existing);
                if (existingId != null) {
                    conversationCache.put(cacheKey, existingId);
                    return existingId;
                }
            } catch (Exception ex) {
                log.debug("conversation_list lookup fallback: {}", ex.getMessage());
            }
        }

        if (session.toolNames().isEmpty() || session.toolNames().contains("conversation_create")) {
            Map<String, Object> createArgs = new LinkedHashMap<>();
            createArgs.put("agent_id", agentId);
            if (title != null && !title.isBlank()) {
                createArgs.put("title", title);
            }
            if (datapackId != null && !datapackId.isBlank()) {
                createArgs.put("datapack_id", datapackId);
            }
            JsonNode created = callTool(session, "conversation_create", createArgs);
            log.info("Meko conversation_create raw response: {}", truncateForLog(extractCombinedText(created)));
            String convId = parseFirstUuid(created);
            if (convId != null) {
                conversationCache.put(cacheKey, convId);
                return convId;
            }
        }
        return null;
    }

    private String findUuidInNode(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isObject()) {
            String direct = firstNonBlank(node, "conversation_id", "conversationId", "id", "uuid");
            if (direct != null && UUID_PATTERN.matcher(direct).matches()) {
                return direct;
            }
            for (var entry : node.properties()) {
                String nested = findUuidInNode(entry.getValue());
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                String nested = findUuidInNode(item);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private void assertConfigured() {
        if (!isConfigured()) {
            throw new InvalidStateException(
                    "Meko API key is not configured. Add app.meko.api-key=mko_tkn_... to application-local.properties");
        }
    }

    private McpSession initializeSession() {
        Map<String, Object> initParams = Map.of(
                "protocolVersion", "2024-11-05",
                "capabilities", Map.of(),
                "clientInfo", Map.of("name", "agriconnect-backend", "version", "1.0.0"));

        ResponseEntity<String> initResponse = postJsonRpcRaw(null, "initialize", initParams, true);
        String sessionId = initResponse.getHeaders().getFirst("Mcp-Session-Id");
        parseRpcPayload(initResponse.getBody());

        try {
            Map<String, Object> notification = Map.of("jsonrpc", "2.0", "method", "notifications/initialized");
            RestClient.RequestBodySpec req = restClient.post()
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .header(HttpHeaders.ACCEPT, MCP_ACCEPT)
                    .contentType(MediaType.APPLICATION_JSON);
            if (sessionId != null && !sessionId.isBlank()) {
                req = req.header("Mcp-Session-Id", sessionId);
            }
            req.body(notification).retrieve().toBodilessEntity();
        } catch (RestClientException ex) {
            log.debug("MCP initialized notification note: {}", ex.getMessage());
        }

        List<String> toolNames = new ArrayList<>();
        try {
            ResponseEntity<String> toolsResp = postJsonRpcRaw(sessionId, "tools/list", Map.of(), true);
            JsonNode toolsResult = parseRpcPayload(toolsResp.getBody()).path("result").path("tools");
            if (toolsResult.isArray()) {
                for (JsonNode tool : toolsResult) {
                    String name = tool.path("name").asString("");
                    if (!name.isBlank()) {
                        toolNames.add(name);
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Could not enumerate tools/list: {}", ex.getMessage());
        }

        return new McpSession(sessionId, toolNames);
    }

    private String resolveToolName(McpSession session, String preferred, String fallback) {
        if (session.toolNames().isEmpty() || session.toolNames().contains(preferred)) {
            return preferred;
        }
        if (session.toolNames().contains(fallback)) {
            return fallback;
        }
        return preferred;
    }

    private JsonNode callTool(McpSession session, String toolName, Map<String, Object> arguments) {
        Map<String, Object> params = Map.of(
                "name", toolName,
                "arguments", arguments);
        ResponseEntity<String> response = postJsonRpcRaw(session.sessionId(), "tools/call", params, true);
        JsonNode rpcNode = parseRpcPayload(response.getBody());
        if (rpcNode.has("error") && !rpcNode.get("error").isNull()) {
            throw new InvalidStateException("Meko tool '" + toolName + "' error: "
                    + rpcNode.get("error").path("message").asString(rpcNode.get("error").toString()));
        }
        JsonNode result = rpcNode.path("result");
        if (result.path("isError").asBoolean(false)) {
            throw new InvalidStateException("Meko tool '" + toolName + "' returned error: "
                    + extractCombinedText(result));
        }

        // Meko sometimes returns application-level {"error": "..."} inside content text with isError=false
        JsonNode unwrapped = unwrapToolResultJson(result);
        if (unwrapped.isObject() && unwrapped.has("error") && !unwrapped.get("error").isNull()) {
            String errCode = unwrapped.get("error").asString("");
            String detail = unwrapped.path("detail").asString("");
            if (!errCode.isBlank()) {
                throw new InvalidStateException("Meko tool '" + toolName + "' failed (" + errCode + "): " + detail);
            }
        }
        return result;
    }

    private ResponseEntity<String> postJsonRpcRaw(String sessionId, String method, Map<String, Object> params, boolean includeId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jsonrpc", "2.0");
        if (includeId) {
            payload.put("id", requestSequence.getAndIncrement());
        }
        payload.put("method", method);
        payload.put("params", params);

        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .header(HttpHeaders.ACCEPT, MCP_ACCEPT)
                    .contentType(MediaType.APPLICATION_JSON);
            if (sessionId != null && !sessionId.isBlank()) {
                spec = spec.header("Mcp-Session-Id", sessionId);
            }
            return spec.body(payload).retrieve().toEntity(String.class);
        } catch (RestClientException ex) {
            throw new InvalidStateException("Failed to call Meko MCP server: " + ex.getMessage());
        }
    }

    private JsonNode unwrapToolResultJson(JsonNode result) {
        if (result == null || result.isMissingNode()) {
            return objectMapper.createObjectNode();
        }
        if (result.has("structuredContent") && !result.get("structuredContent").isNull()) {
            return result.get("structuredContent");
        }
        String combinedText = extractCombinedText(result).trim();
        if (combinedText.startsWith("{") || combinedText.startsWith("[")) {
            try {
                return objectMapper.readTree(combinedText);
            } catch (Exception ignored) {
                // ignore if plain text
            }
        }
        return result;
    }

    private void collectDatapacksRecursively(JsonNode node, List<MekoDatapackInfo> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectDatapacksRecursively(child, out);
            }
            return;
        }
        if (node.isObject()) {
            String id = firstNonBlank(node, "id", "datapack_id", "datapackId", "pack_id", "uuid");
            String name = firstNonBlank(node, "name", "title", "datapack_name", "datapackName");
            if (id != null && name != null) {
                out.add(new MekoDatapackInfo(id, name));
                return;
            }
            if (id != null && node.size() <= 4 && !node.has("content")) {
                out.add(new MekoDatapackInfo(id, null));
            }
            node.properties().forEach(entry -> collectDatapacksRecursively(entry.getValue(), out));
        }
    }

    private void collectMemoriesRecursively(JsonNode node, List<MekoMemoryHit> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectMemoriesRecursively(child, out);
            }
            return;
        }
        if (node.isObject()) {
            String text = firstNonBlank(node, "text", "memory", "content_text", "summary");
            if (text != null && !node.has("content")) {
                String id = firstNonBlank(node, "id", "memory_id", "memoryId");
                out.add(new MekoMemoryHit(id != null ? id : UUID.randomUUID().toString(), text));
                return;
            }
            node.properties().forEach(entry -> collectMemoriesRecursively(entry.getValue(), out));
        }
    }

    private String extractCombinedText(JsonNode result) {
        if (result == null || result.isMissingNode() || result.isNull()) {
            return "";
        }
        JsonNode content = result.path("content");
        if (content.isArray() && !content.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : content) {
                String text = part.path("text").asString("");
                if (!text.isBlank()) {
                    if (!sb.isEmpty()) {
                        sb.append('\n');
                    }
                    sb.append(text);
                }
            }
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        }
        return result.toString();
    }

    private String firstNonBlank(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) {
            return null;
        }
        for (String field : fields) {
            if (node.has(field) && !node.get(field).isNull() && node.get(field).isValueNode()) {
                String val = node.get(field).asString("").trim();
                if (!val.isBlank()) {
                    return val;
                }
            }
        }
        return null;
    }

    private String truncateForLog(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        return singleLine.length() > 300 ? singleLine.substring(0, 300) + "..." : singleLine;
    }
}
