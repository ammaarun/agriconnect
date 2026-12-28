package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.service.MekoGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MekoRestMcpClient implements MekoGateway {

    private static final Logger log = LoggerFactory.getLogger(MekoRestMcpClient.class);
    private static final String MCP_ACCEPT = "application/json, text/event-stream";
    private static final String DEFAULT_AGENT_ID = "agriconnect-agent";
    private static final int KB_HEAD_BYTES = 3072;
    private static final int MAX_KB_FILE_BYTES = 5 * 1024 * 1024;
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 5_000L;
    private static final long DEFAULT_READ_TIMEOUT_MS = 15_000L;
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern CONVERSATION_ID_PATTERN = Pattern.compile(
            "^(?:[0-9a-fA-F]{32}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$");
    private static final Pattern CONVERSATION_ID_FINDER = Pattern.compile(
            "(?:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|\\b[0-9a-fA-F]{32}\\b)");

    private final RestClient restClient;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String mcpUrl;
    private final String apiKey;
    private final String defaultConsumerDatapackId;
    private final String defaultFarmerDatapackId;
    private final AtomicLong requestSequence = new AtomicLong(1);
    private final Map<String, String> conversationCache = new ConcurrentHashMap<>();

    private record McpSession(String sessionId, List<String> toolNames) {
    }

    private record McpCallOutcome(JsonNode result, String conversationId) {
    }

    public MekoRestMcpClient(ObjectMapper objectMapper, String mcpUrl, String apiKey) {
        this(
                objectMapper,
                buildTimeoutRestClient(mcpUrl, DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_READ_TIMEOUT_MS),
                mcpUrl,
                apiKey,
                "",
                "");
    }

    public MekoRestMcpClient(
            ObjectMapper objectMapper,
            String mcpUrl,
            String apiKey,
            long connectTimeoutMs,
            long readTimeoutMs) {
        this(
                objectMapper,
                buildTimeoutRestClient(mcpUrl, connectTimeoutMs, readTimeoutMs),
                mcpUrl,
                apiKey,
                "",
                "");
    }

    @Autowired
    public MekoRestMcpClient(
            ObjectMapper objectMapper,
            @Value("${app.meko.mcp-url:https://mcp.mekodata.ai/mcp}") String mcpUrl,
            @Value("${app.meko.api-key:}") String apiKey,
            @Value("${app.meko.consumer-datapack-id:}") String defaultConsumerDatapackId,
            @Value("${app.meko.farmer-datapack-id:}") String defaultFarmerDatapackId,
            @Value("${app.meko.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${app.meko.read-timeout-ms:15000}") long readTimeoutMs) {
        this(
                objectMapper,
                buildTimeoutRestClient(mcpUrl, connectTimeoutMs, readTimeoutMs),
                mcpUrl,
                apiKey,
                defaultConsumerDatapackId,
                defaultFarmerDatapackId);
    }

    private static RestClient buildTimeoutRestClient(String mcpUrl, long connectTimeoutMs, long readTimeoutMs) {
        long safeConnectMs = Math.max(100L, connectTimeoutMs);
        long safeReadMs = Math.max(100L, readTimeoutMs);
        HttpClient mcpHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(safeConnectMs))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(mcpHttpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(safeReadMs));
        return RestClient.builder()
                .baseUrl(mcpUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public MekoRestMcpClient(
            ObjectMapper objectMapper,
            RestClient restClient,
            String mcpUrl,
            String apiKey,
            String defaultConsumerDatapackId,
            String defaultFarmerDatapackId) {
        this.objectMapper = objectMapper;
        this.restClient = restClient;
        this.mcpUrl = mcpUrl;
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.defaultConsumerDatapackId = defaultConsumerDatapackId != null ? defaultConsumerDatapackId.trim() : "";
        this.defaultFarmerDatapackId = defaultFarmerDatapackId != null ? defaultFarmerDatapackId.trim() : "";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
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
                    "Meko API key is not configured");
        }
        try {
            McpSession session = initializeSession();
            String bootstrapDatapackId = preferredBootstrapDatapackId();
            String listTool = resolveToolName(session, "datapack_list", "datapack_search");
            JsonNode datapacksNode = callToolWithConversation(
                    session,
                    bootstrapDatapackId,
                    DEFAULT_AGENT_ID,
                    "AgriConnect Connection Check",
                    listTool,
                    convId -> {
                        Map<String, Object> listArgs = new LinkedHashMap<>();
                        listArgs.put("conversation_id", convId);
                        if (bootstrapDatapackId != null && !bootstrapDatapackId.isBlank()) {
                            listArgs.put("datapack_id", bootstrapDatapackId);
                        }
                        return listArgs;
                    });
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
        String bootstrapDatapackId = preferredBootstrapDatapackId();
        String listTool = resolveToolName(session, "datapack_list", "datapack_search");

        JsonNode listResult = callToolWithConversation(
                session,
                bootstrapDatapackId,
                DEFAULT_AGENT_ID,
                "Provision datapack " + preferredName,
                listTool,
                convId -> {
                    Map<String, Object> listArgs = new LinkedHashMap<>();
                    listArgs.put("conversation_id", convId);
                    if (bootstrapDatapackId != null && !bootstrapDatapackId.isBlank()) {
                        listArgs.put("datapack_id", bootstrapDatapackId);
                    }
                    return listArgs;
                });

        List<MekoDatapackInfo> existing = parseDatapacksFromResult(listResult);
        for (MekoDatapackInfo info : existing) {
            if (preferredName.equalsIgnoreCase(info.name())) {
                return info;
            }
        }

        JsonNode created = callToolWithConversation(
                session,
                bootstrapDatapackId,
                DEFAULT_AGENT_ID,
                "Provision datapack " + preferredName,
                "datapack_create",
                convId -> {
                    Map<String, Object> createArgs = new LinkedHashMap<>();
                    createArgs.put("name", preferredName);
                    createArgs.put("conversation_id", convId);
                    return createArgs;
                });

        MekoDatapackInfo createdInfo = parseSingleDatapackFromResult(created, preferredName);
        if (createdInfo != null && createdInfo.id() != null && !createdInfo.id().isBlank()) {
            return createdInfo;
        }

        JsonNode refreshedResult = callToolWithConversation(
                session,
                bootstrapDatapackId,
                DEFAULT_AGENT_ID,
                "Provision datapack " + preferredName,
                listTool,
                convId -> {
                    Map<String, Object> listArgs = new LinkedHashMap<>();
                    listArgs.put("conversation_id", convId);
                    if (bootstrapDatapackId != null && !bootstrapDatapackId.isBlank()) {
                        listArgs.put("datapack_id", bootstrapDatapackId);
                    }
                    return listArgs;
                });

        List<MekoDatapackInfo> refreshed = parseDatapacksFromResult(refreshedResult);
        return refreshed.stream()
                .filter(dp -> preferredName.equalsIgnoreCase(dp.name()))
                .findFirst()
                .orElseThrow(() -> new InvalidStateException(
                        "Meko did not return an ID for datapack " + preferredName));
    }

    @Override
    public List<MekoMemoryHit> searchMemories(String datapackId, String agentId, String query) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        JsonNode result = callToolWithConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                "Memory search",
                "memory_search",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("query", query);
                    args.put("conversation_id", convId);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    args.put("agent_id", effectiveAgent);
                    return args;
                });
        return parseMemoriesFromResult(result);
    }

    @Override
    public MekoContextSearchResult contextSearch(String datapackId,
                                                 String agentId,
                                                 String query,
                                                 String forceSource,
                                                 int limit) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        if (!session.toolNames().isEmpty() && !session.toolNames().contains("context_search")) {
            List<MekoContextHit> memHits = searchMemories(routingDatapackId, effectiveAgent, query).stream()
                    .map(h -> new MekoContextHit("memory", h.id(), h.text(), "memory"))
                    .toList();
            return new MekoContextSearchResult(List.of(), memHits, List.of());
        }

        JsonNode result = callToolWithConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                "Context search",
                "context_search",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("query", query);
                    args.put("conversation_id", convId);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    args.put("agent_id", effectiveAgent);
                    args.put("limit", Math.max(1, Math.min(limit, 20)));
                    if (forceSource != null && !forceSource.isBlank()) {
                        args.put("force_source", forceSource);
                    }
                    return args;
                });
        return parseContextSearchResult(result);
    }

    @Override
    public List<MekoContextHit> searchKnowledgeBase(String datapackId,
                                                    String agentId,
                                                    String query,
                                                    int limit) {
        assertConfigured();
        String routingDatapackId = resolveRoutingDatapackId(datapackId);
        if (routingDatapackId == null || routingDatapackId.isBlank()) {
            return List.of();
        }
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;

        JsonNode result = callToolWithConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                "Knowledge base search",
                "knowledgebase_search",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("query", query);
                    args.put("conversation_id", convId);
                    args.put("datapack_id", routingDatapackId);
                    args.put("agent_id", effectiveAgent);
                    args.put("limit", Math.max(1, Math.min(limit, 20)));
                    return args;
                });
        return parseKnowledgeBaseHits(result);
    }

    @Override
    public MekoKbUploadResult uploadKnowledgeBaseMarkdown(String datapackId,
                                                            String agentId,
                                                            String filename,
                                                            String markdownContent) {
        return uploadKnowledgeBaseMarkdownTracked(datapackId, agentId, null, filename, markdownContent);
    }

    @Override
    public MekoKbUploadResult uploadKnowledgeBaseMarkdownTracked(String datapackId,
                                                                   String agentId,
                                                                   String preferredConversationId,
                                                                   String filename,
                                                                   String markdownContent) {
        assertConfigured();
        if (markdownContent == null || markdownContent.isBlank()) {
            return new MekoKbUploadResult("", false, "EMPTY", "Knowledge base document is empty", "", "");
        }
        byte[] bytes = markdownContent.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_KB_FILE_BYTES) {
            throw new InvalidStateException("Knowledge base document exceeds 5 MB free-tier file limit");
        }

        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        String sha256Hex = sha256Hex(bytes);
        int headLength = Math.min(bytes.length, KB_HEAD_BYTES);
        byte[] headBytes = new byte[headLength];
        System.arraycopy(bytes, 0, headBytes, 0, headLength);
        String headBase64 = Base64.getEncoder().encodeToString(headBytes);

        McpCallOutcome uploadOutcome = callToolWithPreferredConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                preferredConversationId,
                "Publish KB context",
                "knowledgebase_upload_document",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("filename", filename);
                    args.put("size", bytes.length);
                    args.put("content_hash", sha256Hex);
                    args.put("conversation_id", convId);
                    args.put("content_head_base64", headBase64);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    args.put("agent_id", effectiveAgent);
                    return args;
                });
        JsonNode spec = unwrapToolResultJson(uploadOutcome.result());

        boolean alreadyUploaded = spec.path("already_uploaded").asBoolean(false);
        String key = firstNonBlank(spec, "key", "document_key");
        String documentId = firstNonBlank(spec, "document_id", "documentId", "id");
        String presignedUrl = firstNonBlank(spec, "url");

        if (alreadyUploaded || presignedUrl == null || presignedUrl.isBlank()) {
            return new MekoKbUploadResult(
                    key != null ? key : "",
                    true,
                    "INDEXED_OR_QUEUED",
                    "Identical knowledge-base brief already exists in Meko (SHA-256 deduplicated)",
                    documentId != null ? documentId : "",
                    uploadOutcome.conversationId());
        }

        uploadPresignedMultipart(presignedUrl, spec.path("fields"), filename, bytes);

        String docState = "UPLOADED";
        if (key != null && !key.isBlank() && session.toolNames().contains("knowledgebase_document_status")) {
            try {
                McpCallOutcome statusOutcome = callToolWithPreferredConversation(
                        session,
                        routingDatapackId,
                        effectiveAgent,
                        uploadOutcome.conversationId(),
                        "Publish KB context",
                        "knowledgebase_document_status",
                        convId -> {
                            Map<String, Object> statusArgs = new LinkedHashMap<>();
                            statusArgs.put("document_key", key);
                            statusArgs.put("conversation_id", convId);
                            if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                                statusArgs.put("datapack_id", routingDatapackId);
                            }
                            statusArgs.put("agent_id", effectiveAgent);
                            return statusArgs;
                        });
                JsonNode statusRes = unwrapToolResultJson(statusOutcome.result());
                String stateVal = firstNonBlank(statusRes, "state", "status");
                if (stateVal != null) {
                    docState = stateVal;
                }
                if (documentId == null || documentId.isBlank()) {
                    documentId = firstNonBlank(statusRes, "document_id", "documentId", "id");
                }
            } catch (Exception ex) {
                log.debug("knowledgebase_document_status check deferred: {}", ex.getMessage());
            }
        }

        return new MekoKbUploadResult(
                key != null ? key : "",
                false,
                docState,
                "Uploaded sanitized brief to Meko Knowledge Base",
                documentId != null ? documentId : "",
                uploadOutcome.conversationId());
    }

    @Override
    public String promoteMemoriesToKnowledgeBase(String datapackId, String agentId, List<String> memoryIds) {
        assertConfigured();
        if (memoryIds == null || memoryIds.isEmpty()) {
            return "";
        }
        List<String> validIds = memoryIds.stream()
                .filter(id -> id != null && UUID_PATTERN.matcher(id).matches())
                .toList();
        if (validIds.isEmpty()) {
            return "";
        }
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        JsonNode result = callToolWithConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                "Promote memory to KB",
                "memory_promote",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("conversation_id", convId);
                    args.put("memory_ids", validIds);
                    args.put("agent_id", effectiveAgent);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    return args;
                });
        return extractCombinedText(result);
    }

    @Override
    public String addMemory(String datapackId, String agentId, String text, Map<String, Object> metadata) {
        return addMemoryTracked(datapackId, agentId, null, text, metadata).rawResponse();
    }

    @Override
    public MekoMemoryMutationResult addMemoryTracked(String datapackId,
                                                     String agentId,
                                                     String preferredConversationId,
                                                     String text,
                                                     Map<String, Object> metadata) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        String serializedMetadata = null;
        if (metadata != null && !metadata.isEmpty()) {
            try {
                serializedMetadata = objectMapper.writeValueAsString(metadata);
            } catch (Exception ex) {
                log.debug("Skipping metadata serialization: {}", ex.getMessage());
            }
        }
        final String finalMetadata = serializedMetadata;

        McpCallOutcome outcome = callToolWithPreferredConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                preferredConversationId,
                "Memory update",
                "memory_add",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("text", text);
                    args.put("conversation_id", convId);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    args.put("agent_id", effectiveAgent);
                    if (finalMetadata != null) {
                        args.put("metadata", finalMetadata);
                    }
                    return args;
                });
        String memoryId = extractMemoryIdFromResult(outcome.result(), routingDatapackId);
        return new MekoMemoryMutationResult(
                memoryId != null ? memoryId : "",
                outcome.conversationId(),
                effectiveAgent,
                extractCombinedText(outcome.result()));
    }

    @Override
    public List<MekoMemoryHit> listMemories(String datapackId,
                                            String agentId,
                                            String preferredConversationId,
                                            int page,
                                            int pageSize) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(pageSize, 100));

        McpCallOutcome outcome = callToolWithPreferredConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                preferredConversationId,
                "List memories",
                "memory_get_all",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("conversation_id", convId);
                    args.put("agent_id", effectiveAgent);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    args.put("page", safePage);
                    args.put("page_size", safeSize);
                    return args;
                });
        return parseMemoriesFromResult(outcome.result());
    }

    @Override
    public MekoMemoryMutationResult updateMemory(String datapackId,
                                                 String agentId,
                                                 String preferredConversationId,
                                                 String memoryId,
                                                 String updatedText) {
        assertConfigured();
        if (memoryId == null || memoryId.isBlank()) {
            throw new InvalidStateException("memory_id is required to update a Meko memory");
        }
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        McpCallOutcome outcome = callToolWithPreferredConversation(
                session,
                routingDatapackId,
                effectiveAgent,
                preferredConversationId,
                "Update memory",
                "memory_update",
                convId -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("memory_id", memoryId.trim());
                    args.put("text", updatedText);
                    args.put("conversation_id", convId);
                    args.put("agent_id", effectiveAgent);
                    if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                        args.put("datapack_id", routingDatapackId);
                    }
                    return args;
                });
        return new MekoMemoryMutationResult(
                memoryId.trim(),
                outcome.conversationId(),
                effectiveAgent,
                extractCombinedText(outcome.result()));
    }

    @Override
    public MekoDeleteResult deleteMemory(String datapackId,
                                         String agentId,
                                         String preferredConversationId,
                                         String memoryId) {
        assertConfigured();
        if (memoryId == null || memoryId.isBlank()) {
            return new MekoDeleteResult(false, false, "", "INVALID_ID", "Missing memory_id");
        }
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);
        try {
            McpCallOutcome outcome = callToolWithPreferredConversation(
                    session,
                    routingDatapackId,
                    effectiveAgent,
                    preferredConversationId,
                    "Delete memory",
                    "memory_delete_by_id",
                    convId -> {
                        Map<String, Object> args = new LinkedHashMap<>();
                        args.put("memory_id", memoryId.trim());
                        args.put("conversation_id", convId);
                        args.put("agent_id", effectiveAgent);
                        if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                            args.put("datapack_id", routingDatapackId);
                        }
                        return args;
                    });
            return new MekoDeleteResult(true, false, outcome.conversationId(), "DELETED", "Deleted memory from Meko");
        } catch (InvalidStateException ex) {
            if (isAlreadyAbsentError(ex.getMessage())) {
                return new MekoDeleteResult(
                        false,
                        true,
                        preferredConversationId != null ? preferredConversationId : "",
                        "ALREADY_ABSENT",
                        truncateForLog(ex.getMessage()));
            }
            return new MekoDeleteResult(
                    false,
                    false,
                    preferredConversationId != null ? preferredConversationId : "",
                    "DELETE_FAILED",
                    truncateForLog(ex.getMessage()));
        } catch (Exception ex) {
            return new MekoDeleteResult(
                    false,
                    false,
                    preferredConversationId != null ? preferredConversationId : "",
                    "DELETE_FAILED",
                    truncateForLog(ex.getMessage()));
        }
    }

    @Override
    public MekoDeleteResult deleteKnowledgeBaseDocument(String datapackId,
                                                        String agentId,
                                                        String preferredConversationId,
                                                        String documentId) {
        assertConfigured();
        if (documentId == null || documentId.isBlank()) {
            return new MekoDeleteResult(false, false, "", "INVALID_ID", "Missing document_id");
        }
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);
        try {
            McpCallOutcome outcome = callToolWithPreferredConversation(
                    session,
                    routingDatapackId,
                    effectiveAgent,
                    preferredConversationId,
                    "Delete KB document",
                    "knowledgebase_delete_document",
                    convId -> {
                        Map<String, Object> args = new LinkedHashMap<>();
                        args.put("document_id", documentId.trim());
                        args.put("conversation_id", convId);
                        if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                            args.put("datapack_id", routingDatapackId);
                        }
                        return args;
                    });
            return new MekoDeleteResult(true, false, outcome.conversationId(), "DELETED", "Deleted KB document from Meko");
        } catch (InvalidStateException ex) {
            if (isAlreadyAbsentError(ex.getMessage())) {
                return new MekoDeleteResult(
                        false,
                        true,
                        preferredConversationId != null ? preferredConversationId : "",
                        "ALREADY_ABSENT",
                        truncateForLog(ex.getMessage()));
            }
            return new MekoDeleteResult(
                    false,
                    false,
                    preferredConversationId != null ? preferredConversationId : "",
                    "DELETE_FAILED",
                    truncateForLog(ex.getMessage()));
        } catch (Exception ex) {
            return new MekoDeleteResult(
                    false,
                    false,
                    preferredConversationId != null ? preferredConversationId : "",
                    "DELETE_FAILED",
                    truncateForLog(ex.getMessage()));
        }
    }

    @Override
    public void recordTrace(String datapackId, String agentId, String title, String inputSummary, String outputSummary) {
        assertConfigured();
        McpSession session = initializeSession();
        String effectiveAgent = (agentId != null && !agentId.isBlank()) ? agentId : DEFAULT_AGENT_ID;
        String routingDatapackId = resolveRoutingDatapackId(datapackId);

        boolean traceRecorded = false;

        if (session.toolNames().isEmpty() || session.toolNames().contains("conversation_add_message")) {
            try {
                callToolWithConversation(
                        session,
                        routingDatapackId,
                        effectiveAgent,
                        title,
                        "conversation_add_message",
                        convId -> {
                            Map<String, Object> msgArgs = new LinkedHashMap<>();
                            msgArgs.put("conversation_id", convId);
                            msgArgs.put("input", inputSummary != null && !inputSummary.isBlank() ? inputSummary : title);
                            msgArgs.put("output", outputSummary != null && !outputSummary.isBlank() ? outputSummary : "Completed");
                            msgArgs.put("agent_id", effectiveAgent);
                            msgArgs.put("reasoning", title);
                            if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                                msgArgs.put("datapack_id", routingDatapackId);
                            }
                            return msgArgs;
                        });
                traceRecorded = true;
            } catch (Exception ex) {
                log.debug("conversation_add_message trace skipped: {}", ex.getMessage());
            }
        }

        if (session.toolNames().contains("artifact_put")) {
            try {
                String markdown = "# " + title + "\n\n- **Agent:** " + effectiveAgent
                        + "\n- **Input:** " + inputSummary
                        + "\n- **Decision Output:** " + outputSummary;
                String base64 = Base64.getEncoder().encodeToString(markdown.getBytes(StandardCharsets.UTF_8));
                String safeFilename = title.replaceAll("[^A-Za-z0-9._-]", "-").toLowerCase(Locale.ROOT) + ".md";

                callToolWithConversation(
                        session,
                        routingDatapackId,
                        effectiveAgent,
                        title,
                        "artifact_put",
                        convId -> {
                            Map<String, Object> args = new LinkedHashMap<>();
                            args.put("filename", safeFilename);
                            args.put("content_base64", base64);
                            args.put("content_type", "text/markdown");
                            args.put("conversation_id", convId);
                            if (routingDatapackId != null && !routingDatapackId.isBlank()) {
                                args.put("datapack_id", routingDatapackId);
                            }
                            args.put("agent_id", effectiveAgent);
                            return args;
                        });
                traceRecorded = true;
            } catch (Exception ex) {
                log.debug("artifact_put trace skipped: {}", ex.getMessage());
            }
        }

        if (!traceRecorded) {
            addMemory(routingDatapackId, effectiveAgent,
                    "[Decision Trace: " + title + "] " + inputSummary + " => " + outputSummary,
                    Map.of("kind", "decision_trace", "title", title));
        }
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

    public MekoContextSearchResult parseContextSearchResult(JsonNode result) {
        JsonNode root = unwrapToolResultJson(result);
        List<MekoContextHit> convHits = new ArrayList<>();
        List<MekoContextHit> memHits = new ArrayList<>();
        List<MekoContextHit> kbHits = new ArrayList<>();

        collectContextBucket(root.path("conversation"), "conversation", convHits);
        collectContextBucket(root.path("conversations"), "conversation", convHits);
        collectContextBucket(root.path("memory"), "memory", memHits);
        collectContextBucket(root.path("memories"), "memory", memHits);
        collectContextBucket(root.path("knowledge_base"), "knowledge_base", kbHits);
        collectContextBucket(root.path("knowledgebase"), "knowledge_base", kbHits);
        collectContextBucket(root.path("kb"), "knowledge_base", kbHits);

        if (convHits.isEmpty() && memHits.isEmpty() && kbHits.isEmpty() && root.has("results")) {
            collectContextBucket(root.path("results"), "context", memHits);
        }

        return new MekoContextSearchResult(convHits, memHits, kbHits);
    }

    public List<MekoContextHit> parseKnowledgeBaseHits(JsonNode result) {
        JsonNode root = unwrapToolResultJson(result);
        List<MekoContextHit> hits = new ArrayList<>();
        collectContextBucket(root, "knowledge_base", hits);
        return hits;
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
        String explicit = findConversationIdInNode(unwrapped, null);
        if (explicit != null) {
            return explicit;
        }
        Matcher matcher = CONVERSATION_ID_FINDER.matcher(extractCombinedText(result));
        return matcher.find() ? matcher.group() : null;
    }

    /**
     * Extracts a conversation ID (32-hex Langfuse trace id or UUID) without confusing datapack or user IDs.
     */
    public String parseConversationId(JsonNode result, String datapackId) {
        return parseConversationId(result, datapackId, null);
    }

    public String parseConversationId(JsonNode result, String datapackId, String expectedAgentId) {
        JsonNode unwrapped = unwrapToolResultJson(result);
        if (unwrapped.isObject() && unwrapped.has("conversations") && unwrapped.get("conversations").isArray()) {
            JsonNode conversations = unwrapped.get("conversations");
            if (conversations.isEmpty()) {
                return null;
            }
            for (JsonNode item : conversations) {
                if (expectedAgentId != null && !expectedAgentId.isBlank() && item.has("agent_id")
                        && !item.get("agent_id").isNull()) {
                    String itemAgent = item.get("agent_id").asString("");
                    if (!expectedAgentId.equals(itemAgent)) {
                        continue;
                    }
                }
                String match = findConversationIdInNode(item, datapackId);
                if (match != null) {
                    return match;
                }
            }
            return null;
        }
        return findConversationIdInNode(unwrapped, datapackId);
    }

    private void uploadPresignedMultipart(String url, JsonNode fieldsNode, String filename, byte[] fileBytes) {
        try {
            String boundary = "----AgriConnectMeko" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream baos = new ByteArrayOutputStream();

            if (fieldsNode != null && fieldsNode.isObject()) {
                for (var entry : fieldsNode.properties()) {
                    writeFormField(baos, boundary, entry.getKey(), entry.getValue().asString(""));
                }
            }

            baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            baos.write("Content-Type: text/markdown\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            baos.write(fileBytes);
            baos.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new InvalidStateException(
                        "Meko S3 knowledge-base upload failed with HTTP " + resp.statusCode());
            }
        } catch (InvalidStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InvalidStateException("Failed uploading brief to Meko knowledge-base S3: " + ex.getMessage());
        }
    }

    private void writeFormField(ByteArrayOutputStream baos, String boundary, String name, String value) throws Exception {
        baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        baos.write(value.getBytes(StandardCharsets.UTF_8));
        baos.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception ex) {
            throw new InvalidStateException("Could not compute SHA-256 digest: " + ex.getMessage());
        }
    }

    private void collectContextBucket(JsonNode node, String defaultSource, List<MekoContextHit> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectContextBucket(child, defaultSource, out);
            }
            return;
        }
        if (node.isObject()) {
            String text = firstNonBlank(node, "text", "content", "chunk", "memory", "summary", "output", "snippet");
            if (text != null) {
                String id = firstNonBlank(node, "id", "document_id", "memory_id", "chunk_id");
                String matchType = firstNonBlank(node, "match_type", "matchType", "source");
                out.add(new MekoContextHit(
                        defaultSource,
                        id != null ? id : UUID.randomUUID().toString(),
                        text,
                        matchType != null ? matchType : defaultSource));
                return;
            }
            for (var entry : node.properties()) {
                collectContextBucket(entry.getValue(), defaultSource, out);
            }
        }
    }

    private JsonNode callToolWithConversation(McpSession session,
                                            String datapackId,
                                            String agentId,
                                            String title,
                                            String toolName,
                                            Function<String, Map<String, Object>> argsBuilder) {
        return callToolWithPreferredConversation(session, datapackId, agentId, null, title, toolName, argsBuilder)
                .result();
    }

    private McpCallOutcome callToolWithPreferredConversation(McpSession session,
                                                             String datapackId,
                                                             String agentId,
                                                             String preferredConversationId,
                                                             String title,
                                                             String toolName,
                                                             Function<String, Map<String, Object>> argsBuilder) {
        String convId = (preferredConversationId != null && !preferredConversationId.isBlank())
                ? preferredConversationId.trim()
                : ensureConversationId(session, datapackId, agentId, title, false);
        if (convId == null || convId.isBlank()) {
            throw new InvalidStateException("Meko did not return a valid conversation_id for agent " + agentId);
        }
        try {
            return new McpCallOutcome(callTool(session, toolName, argsBuilder.apply(convId)), convId);
        } catch (InvalidStateException ex) {
            if (!isConversationLifecycleError(ex.getMessage())) {
                throw ex;
            }
            log.debug("Refreshing Meko conversation for agent {} after error: {}", agentId, ex.getMessage());
            conversationCache.remove(conversationCacheKey(datapackId, agentId));
            String refreshedConvId = ensureConversationId(session, datapackId, agentId, title, true);
            if (refreshedConvId == null || refreshedConvId.isBlank()) {
                throw ex;
            }
            return new McpCallOutcome(callTool(session, toolName, argsBuilder.apply(refreshedConvId)), refreshedConvId);
        }
    }

    private boolean isAlreadyAbsentError(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("not found")
                || lower.contains("not_found")
                || lower.contains("does not exist")
                || lower.contains("404");
    }

    private String extractMemoryIdFromResult(JsonNode result, String excludedDatapackId) {
        JsonNode unwrapped = unwrapToolResultJson(result);
        String id = findMemoryIdInNode(unwrapped, excludedDatapackId);
        if (id != null) {
            return id;
        }
        String raw = extractCombinedText(result);
        Matcher m = UUID_PATTERN.matcher(raw);
        while (m.find()) {
            String candidate = m.group();
            if (excludedDatapackId == null || !excludedDatapackId.equalsIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private String findMemoryIdInNode(JsonNode node, String excludedId) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isObject()) {
            String direct = firstNonBlank(node, "memory_id", "memoryId", "id", "uuid");
            if (direct != null && (excludedId == null || !excludedId.equalsIgnoreCase(direct))) {
                return direct;
            }
            for (var entry : node.properties()) {
                String k = entry.getKey();
                if ("conversation_id".equals(k) || "conversationId".equals(k)
                        || "datapack_id".equals(k) || "datapackId".equals(k)
                        || "user_id".equals(k) || "project_id".equals(k)) {
                    continue;
                }
                String nested = findMemoryIdInNode(entry.getValue(), excludedId);
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                String nested = findMemoryIdInNode(item, excludedId);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private boolean isConversationLifecycleError(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("conversation_id")
                || lower.contains("conversation not found")
                || lower.contains("conversation_not_found")
                || lower.contains("stored chat");
    }

    private String preferredBootstrapDatapackId() {
        if (!defaultFarmerDatapackId.isBlank()) {
            return defaultFarmerDatapackId;
        }
        if (!defaultConsumerDatapackId.isBlank()) {
            return defaultConsumerDatapackId;
        }
        return null;
    }

    private String resolveRoutingDatapackId(String datapackId) {
        return (datapackId != null && !datapackId.isBlank()) ? datapackId.trim() : null;
    }

    private String conversationCacheKey(String datapackId, String agentId) {
        return (datapackId != null && !datapackId.isBlank() ? datapackId : "bootstrap") + "::" + agentId;
    }

    private String ensureConversationId(McpSession session,
                                        String datapackId,
                                        String agentId,
                                        String title,
                                        boolean forceRefresh) {
        String cacheKey = conversationCacheKey(datapackId, agentId);
        if (!forceRefresh) {
            String cached = conversationCache.get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                return cached;
            }
        }

        if (!forceRefresh && session.toolNames().contains("conversation_list")) {
            try {
                Map<String, Object> listArgs = new LinkedHashMap<>();
                if (datapackId != null && !datapackId.isBlank()) {
                    listArgs.put("datapack_id", datapackId);
                }
                listArgs.put("agent_id", agentId);
                JsonNode existing = callTool(session, "conversation_list", listArgs);
                String existingId = parseConversationId(existing, datapackId, agentId);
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
            createArgs.put("session_id", forceRefresh
                    ? "agriconnect:" + cacheKey + ":" + UUID.randomUUID()
                    : "agriconnect:" + cacheKey);
            if (title != null && !title.isBlank()) {
                createArgs.put("title", title);
            }
            if (datapackId != null && !datapackId.isBlank()) {
                createArgs.put("datapack_id", datapackId);
            }
            JsonNode created = callTool(session, "conversation_create", createArgs);
            String convId = parseConversationId(created, datapackId, agentId);
            if (convId != null) {
                conversationCache.put(cacheKey, convId);
                return convId;
            }
        }
        return null;
    }

    private String findConversationIdInNode(JsonNode node, String excludedId) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isObject()) {
            String direct = firstNonBlank(node, "conversation_id", "conversationId", "id", "uuid");
            if (direct != null
                    && CONVERSATION_ID_PATTERN.matcher(direct).matches()
                    && (excludedId == null || !excludedId.equalsIgnoreCase(direct))) {
                return direct;
            }
            for (var entry : node.properties()) {
                String key = entry.getKey();
                if ("datapack_id".equals(key)
                        || "datapackId".equals(key)
                        || "project_id".equals(key)
                        || "langfuse_project_id".equals(key)
                        || "user_id".equals(key)
                        || "app_id".equals(key)
                        || "run_id".equals(key)) {
                    continue;
                }
                String nested = findConversationIdInNode(entry.getValue(), excludedId);
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                String nested = findConversationIdInNode(item, excludedId);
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
            if (isTimeoutException(ex)) {
                log.warn("Meko MCP request timed out on method={}", method);
                throw new InvalidStateException("Meko MCP request timed out");
            }
            throw new InvalidStateException("Failed to call Meko MCP server: " + truncateForLog(ex.getMessage()));
        }
    }

    private boolean isTimeoutException(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof HttpTimeoutException || cursor instanceof SocketTimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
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
