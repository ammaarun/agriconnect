package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.CampaignStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record MarketingCampaignResponse(
        UUID id,
        UUID targetProductId,
        String targetProductName,
        String mekoDatapackId,
        int cycleNumber,
        String objective,
        String targetSegment,
        String campaignTitle,
        String promoMessage,
        BigDecimal recommendedDiscountPct,
        String mekoLearningsUsed,
        String decisionTrace,
        CampaignStatus status,
        int conversionsCount,
        BigDecimal revenueImpact,
        String outcomeNotes,
        Instant createdAt
) {
}
