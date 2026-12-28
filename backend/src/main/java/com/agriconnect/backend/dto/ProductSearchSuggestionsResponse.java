package com.agriconnect.backend.dto;

import java.util.List;

public record ProductSearchSuggestionsResponse(
        String query,
        boolean fuzzyMatched,
        List<ProductSuggestionItemResponse> products,
        List<PublicCategoryInfo> categories
) {
}
