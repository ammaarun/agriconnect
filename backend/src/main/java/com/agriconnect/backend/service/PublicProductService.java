package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.enums.FarmingType;

import java.math.BigDecimal;
import java.util.UUID;

public interface PublicProductService {

    PageResponse<PublicProductSummaryResponse> browseProducts(
            String search,
            UUID categoryId,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            FarmingType farmingType,
            Boolean inStockOnly,
            int page,
            int size,
            String sortBy,
            String sortDir);

    PublicProductDetailResponse getProductDetails(UUID productId);
}
