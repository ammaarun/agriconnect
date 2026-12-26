package com.agriconnect.backend.service;

import java.util.ArrayList;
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

    record MekoContextHit(String source, String id, String text, String matchType) {
    }

    record MekoContextSearchResult(
            List<MekoContextHit> conversationHits,
            List<MekoContextHit> memoryHits,
            List<MekoContextHit> knowledgeBaseHits
    ) {
        public List<String> allTexts() {
            List<String> combined = new ArrayList<>();
            knowledgeBaseHits.stream().map(MekoContextHit::text).forEach(combined::add);
            memoryHits.stream().map(MekoContextHit::text).forEach(combined::add);
            conversationHits.stream().map(MekoContextHit::text).forEach(combined::add);
            return combined;
        }

        public boolean isEmpty() {
            return conversationHits.isEmpty() && memoryHits.isEmpty() && knowledgeBaseHits.isEmpty();
        }
    }

    record MekoMemoryMutationResult(
            String memoryId,
            String conversationId,
            String agentId,
            String rawResponse
    ) {
    }

    record MekoDeleteResult(
            boolean deleted,
            boolean alreadyAbsent,
            String conversationId,
            String state,
            String message
    ) {
    }

    record MekoKbUploadResult(
            String documentKey,
            boolean alreadyUploaded,
            String state,
            String message,
            String documentId,
            String conversationId
    ) {
        public MekoKbUploadResult(String documentKey, boolean alreadyUploaded, String state, String message) {
            this(documentKey, alreadyUploaded, state, message, "", "");
        }
    }

    boolean isConfigured();

    MekoConnectionStatus checkConnection();

    MekoDatapackInfo ensureDatapack(String preferredName);

    List<MekoMemoryHit> searchMemories(String datapackId, String agentId, String query);

    String addMemory(String datapackId, String agentId, String text, Map<String, Object> metadata);

    void recordTrace(String datapackId, String agentId, String title, String inputSummary, String outputSummary);

    default MekoContextSearchResult contextSearch(String datapackId,
                                                  String agentId,
                                                  String query,
                                                  String forceSource,
                                                  int limit) {
        return new MekoContextSearchResult(List.of(), List.of(), List.of());
    }

    default List<MekoContextHit> searchKnowledgeBase(String datapackId,
                                                     String agentId,
                                                     String query,
                                                     int limit) {
        return List.of();
    }

    default MekoKbUploadResult uploadKnowledgeBaseMarkdown(String datapackId,
                                                             String agentId,
                                                             String filename,
                                                             String markdownContent) {
        return new MekoKbUploadResult("", false, "SKIPPED", "Knowledge-base upload not implemented");
    }

    default String promoteMemoriesToKnowledgeBase(String datapackId,
                                                  String agentId,
                                                  List<String> memoryIds) {
        return "";
    }

    default MekoMemoryMutationResult addMemoryTracked(String datapackId,
                                                      String agentId,
                                                      String preferredConversationId,
                                                      String text,
                                                      Map<String, Object> metadata) {
        String raw = addMemory(datapackId, agentId, text, metadata);
        return new MekoMemoryMutationResult(
                "",
                preferredConversationId != null ? preferredConversationId : "",
                agentId != null ? agentId : "",
                raw != null ? raw : "");
    }

    default List<MekoMemoryHit> listMemories(String datapackId,
                                             String agentId,
                                             String preferredConversationId,
                                             int page,
                                             int pageSize) {
        return List.of();
    }

    default MekoMemoryMutationResult updateMemory(String datapackId,
                                                  String agentId,
                                                  String preferredConversationId,
                                                  String memoryId,
                                                  String updatedText) {
        return new MekoMemoryMutationResult(
                memoryId != null ? memoryId : "",
                preferredConversationId != null ? preferredConversationId : "",
                agentId != null ? agentId : "",
                "");
    }

    default MekoDeleteResult deleteMemory(String datapackId,
                                          String agentId,
                                          String preferredConversationId,
                                          String memoryId) {
        return new MekoDeleteResult(
                false,
                false,
                preferredConversationId != null ? preferredConversationId : "",
                "NOT_IMPLEMENTED",
                "Memory deletion not implemented");
    }

    default MekoKbUploadResult uploadKnowledgeBaseMarkdownTracked(String datapackId,
                                                                    String agentId,
                                                                    String preferredConversationId,
                                                                    String filename,
                                                                    String markdownContent) {
        return uploadKnowledgeBaseMarkdown(datapackId, agentId, filename, markdownContent);
    }

    default MekoDeleteResult deleteKnowledgeBaseDocument(String datapackId,
                                                         String agentId,
                                                         String preferredConversationId,
                                                         String documentId) {
        return new MekoDeleteResult(
                false,
                false,
                preferredConversationId != null ? preferredConversationId : "",
                "NOT_IMPLEMENTED",
                "Knowledge-base document deletion not implemented");
    }
}
