package com.agriconnect.backend.dto;

import java.util.List;

public record ContextBridgeReportResponse(
        String consumerDatapackId,
        String farmerDatapackId,
        boolean mekoConfigured,
        boolean piiCheckPassed,
        int redactedFieldCount,
        String privacyNote,
        List<CategoryDemandSignalResponse> demandSignals,
        List<String> topSanitizedSearchTopics,
        List<String> mkbHighlights,
        String sanitizedMarkdownBrief,
        String kbUploadStatus,
        String kbDocumentKey,
        boolean publishSucceeded,
        boolean idempotentReuse,
        String contentChecksum
) {
    public ContextBridgeReportResponse(
            String consumerDatapackId,
            String farmerDatapackId,
            boolean mekoConfigured,
            boolean piiCheckPassed,
            int redactedFieldCount,
            String privacyNote,
            List<CategoryDemandSignalResponse> demandSignals,
            List<String> topSanitizedSearchTopics,
            List<String> mkbHighlights,
            String sanitizedMarkdownBrief,
            String kbUploadStatus,
            String kbDocumentKey) {
        this(consumerDatapackId, farmerDatapackId, mekoConfigured, piiCheckPassed, redactedFieldCount,
                privacyNote, demandSignals, topSanitizedSearchTopics, mkbHighlights, sanitizedMarkdownBrief,
                kbUploadStatus, kbDocumentKey,
                kbUploadStatus != null && !kbUploadStatus.isBlank()
                        && !kbUploadStatus.contains("NOT_CONFIGURED")
                        && !kbUploadStatus.contains("FAILED")
                        && !kbUploadStatus.equals("PREVIEW_ONLY")
                        && !kbUploadStatus.equals("SKIPPED")
                        && !kbUploadStatus.equals("EMPTY"),
                false,
                "");
    }

    public ContextBridgeReportResponse(
            String consumerDatapackId,
            String farmerDatapackId,
            boolean mekoConfigured,
            boolean piiCheckPassed,
            int redactedFieldCount,
            String privacyNote,
            List<CategoryDemandSignalResponse> demandSignals,
            List<String> topSanitizedSearchTopics,
            List<String> mkbHighlights,
            String sanitizedMarkdownBrief,
            String kbUploadStatus,
            String kbDocumentKey,
            boolean publishSucceeded) {
        this(consumerDatapackId, farmerDatapackId, mekoConfigured, piiCheckPassed, redactedFieldCount,
                privacyNote, demandSignals, topSanitizedSearchTopics, mkbHighlights, sanitizedMarkdownBrief,
                kbUploadStatus, kbDocumentKey, publishSucceeded, false, "");
    }
}
