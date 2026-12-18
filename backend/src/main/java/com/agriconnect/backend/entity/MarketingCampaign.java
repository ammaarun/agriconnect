package com.agriconnect.backend.entity;

import com.agriconnect.backend.enums.CampaignStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "marketing_campaigns")
public class MarketingCampaign extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "farmer_id", nullable = false)
    private FarmerProfile farmer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_product_id")
    private Product targetProduct;

    @Column(name = "meko_datapack_id", nullable = false, length = 120)
    private String mekoDatapackId;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber;

    @Column(name = "objective", nullable = false, length = 300)
    private String objective;

    @Column(name = "target_segment", nullable = false, length = 200)
    private String targetSegment;

    @Column(name = "campaign_title", nullable = false, length = 200)
    private String campaignTitle;

    @Column(name = "promo_message", nullable = false, columnDefinition = "TEXT")
    private String promoMessage;

    @Column(name = "recommended_discount_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal recommendedDiscountPct = BigDecimal.ZERO;

    @Column(name = "meko_learnings_used", columnDefinition = "TEXT")
    private String mekoLearningsUsed;

    @Column(name = "decision_trace", nullable = false, columnDefinition = "TEXT")
    private String decisionTrace;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CampaignStatus status = CampaignStatus.GENERATED;

    @Column(name = "conversions_count", nullable = false)
    private int conversionsCount = 0;

    @Column(name = "revenue_impact", nullable = false, precision = 12, scale = 2)
    private BigDecimal revenueImpact = BigDecimal.ZERO;

    @Column(name = "outcome_notes", columnDefinition = "TEXT")
    private String outcomeNotes;

    public FarmerProfile getFarmer() {
        return farmer;
    }

    public void setFarmer(FarmerProfile farmer) {
        this.farmer = farmer;
    }

    public Product getTargetProduct() {
        return targetProduct;
    }

    public void setTargetProduct(Product targetProduct) {
        this.targetProduct = targetProduct;
    }

    public String getMekoDatapackId() {
        return mekoDatapackId;
    }

    public void setMekoDatapackId(String mekoDatapackId) {
        this.mekoDatapackId = mekoDatapackId;
    }

    public int getCycleNumber() {
        return cycleNumber;
    }

    public void setCycleNumber(int cycleNumber) {
        this.cycleNumber = cycleNumber;
    }

    public String getObjective() {
        return objective;
    }

    public void setObjective(String objective) {
        this.objective = objective;
    }

    public String getTargetSegment() {
        return targetSegment;
    }

    public void setTargetSegment(String targetSegment) {
        this.targetSegment = targetSegment;
    }

    public String getCampaignTitle() {
        return campaignTitle;
    }

    public void setCampaignTitle(String campaignTitle) {
        this.campaignTitle = campaignTitle;
    }

    public String getPromoMessage() {
        return promoMessage;
    }

    public void setPromoMessage(String promoMessage) {
        this.promoMessage = promoMessage;
    }

    public BigDecimal getRecommendedDiscountPct() {
        return recommendedDiscountPct;
    }

    public void setRecommendedDiscountPct(BigDecimal recommendedDiscountPct) {
        this.recommendedDiscountPct = recommendedDiscountPct;
    }

    public String getMekoLearningsUsed() {
        return mekoLearningsUsed;
    }

    public void setMekoLearningsUsed(String mekoLearningsUsed) {
        this.mekoLearningsUsed = mekoLearningsUsed;
    }

    public String getDecisionTrace() {
        return decisionTrace;
    }

    public void setDecisionTrace(String decisionTrace) {
        this.decisionTrace = decisionTrace;
    }

    public CampaignStatus getStatus() {
        return status;
    }

    public void setStatus(CampaignStatus status) {
        this.status = status;
    }

    public int getConversionsCount() {
        return conversionsCount;
    }

    public void setConversionsCount(int conversionsCount) {
        this.conversionsCount = conversionsCount;
    }

    public BigDecimal getRevenueImpact() {
        return revenueImpact;
    }

    public void setRevenueImpact(BigDecimal revenueImpact) {
        this.revenueImpact = revenueImpact;
    }

    public String getOutcomeNotes() {
        return outcomeNotes;
    }

    public void setOutcomeNotes(String outcomeNotes) {
        this.outcomeNotes = outcomeNotes;
    }
}
