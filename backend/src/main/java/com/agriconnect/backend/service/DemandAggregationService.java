package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CategoryDemandSignalResponse;

import java.util.List;

public interface DemandAggregationService {

    record DemandSnapshot(
            List<CategoryDemandSignalResponse> signals,
            List<String> topSearchTopics,
            String sanitizedMarkdownBrief
    ) {
    }

    void recordSanitizedSearchTopic(String sanitizedPrompt);

    DemandSnapshot buildAnonymizedDemandSnapshot();
}
