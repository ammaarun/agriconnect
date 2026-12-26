package com.agriconnect.backend.dto;

public record ArtifactReconcileReportResponse(
        int markedExpiredCount,
        int confirmedDeletedCount,
        int failedDeleteCount,
        int purgedPreferencesCount,
        int purgedSearchTopicRowsCount
) {
}
