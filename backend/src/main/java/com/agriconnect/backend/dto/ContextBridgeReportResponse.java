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
        String kbDocumentKey
) {
}
