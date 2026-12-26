package com.agriconnect.backend.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record FarmerContextResponse(
        String opaqueAgentKey,
        String coarseRegion,
        long activeApprovedProductCount,
        long lowStockProductCount,
        long expiringSoonProductCount,
        List<String> topFarmCategories,
        String targetSegmentHint,
        BigDecimal maxAcceptableDiscountPct,
        String seasonalFocus,
        List<String> surplusCategories,
        boolean autoApplyDemandBrief,
        String sanitizedNote,
        int version,
        int rotationNonce,
        Instant expiresAt
) {
}
