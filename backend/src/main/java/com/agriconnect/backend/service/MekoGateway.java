package com.agriconnect.backend.service;

import java.util.List;
import java.util.Map;

public interface MekoGateway {

    record MekoConnectionStatus(
            boolean configured,
            boolean connected,
            String mcpUrl,
            int datapackCount,
            int toolCount,
            String message
    ) {
    }

    record MekoDatapackInfo(String id, String name) {
    }

    record MekoMemoryHit(String id, String text) {
    }

    boolean isConfigured();

    MekoConnectionStatus checkConnection();

    MekoDatapackInfo ensureDatapack(String preferredName);

    List<MekoMemoryHit> searchMemories(String datapackId, String agentId, String query);

    String addMemory(String datapackId, String agentId, String text, Map<String, Object> metadata);

    void recordTrace(String datapackId, String agentId, String title, String inputSummary, String outputSummary);
}
