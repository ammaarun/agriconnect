package com.agriconnect.backend.entity;

import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import com.agriconnect.backend.enums.MekoContextScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "user_context_preferences")
public class UserContextPreference extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "context_scope", nullable = false, length = 40)
    private MekoContextScope contextScope;

    @Enumerated(EnumType.STRING)
    @Column(name = "farming_preference", nullable = false, length = 20)
    private ContextFarmingPreference farmingPreference = ContextFarmingPreference.ANY;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_band", nullable = false, length = 20)
    private ContextBudgetBand budgetBand = ContextBudgetBand.STANDARD;

    @Column(name = "preferred_categories", length = 500)
    private String preferredCategories;

    @Column(name = "preferred_units", length = 120)
    private String preferredUnits;

    @Column(name = "quality_tags", length = 300)
    private String qualityTags;

    @Column(name = "target_segment_hint", length = 200)
    private String targetSegmentHint;

    @Column(name = "max_acceptable_discount_pct", precision = 5, scale = 2)
    private BigDecimal maxAcceptableDiscountPct;

    @Column(name = "seasonal_focus", length = 150)
    private String seasonalFocus;

    @Column(name = "surplus_categories", length = 500)
    private String surplusCategories;

    @Column(name = "auto_apply_demand_brief", nullable = false)
    private boolean autoApplyDemandBrief = true;

    @Column(name = "sanitized_note", length = 300)
    private String sanitizedNote;

    @Column(name = "opaque_agent_key", length = 80)
    private String opaqueAgentKey;

    @Column(name = "rotation_nonce", nullable = false)
    private int rotationNonce = 1;

    @Column(name = "version", nullable = false)
    private int version = 1;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public MekoContextScope getContextScope() {
        return contextScope;
    }

    public void setContextScope(MekoContextScope contextScope) {
        this.contextScope = contextScope;
    }

    public ContextFarmingPreference getFarmingPreference() {
        return farmingPreference;
    }

    public void setFarmingPreference(ContextFarmingPreference farmingPreference) {
        this.farmingPreference = farmingPreference;
    }

    public ContextBudgetBand getBudgetBand() {
        return budgetBand;
    }

    public void setBudgetBand(ContextBudgetBand budgetBand) {
        this.budgetBand = budgetBand;
    }

    public String getPreferredCategories() {
        return preferredCategories;
    }

    public void setPreferredCategories(String preferredCategories) {
        this.preferredCategories = preferredCategories;
    }

    public String getPreferredUnits() {
        return preferredUnits;
    }

    public void setPreferredUnits(String preferredUnits) {
        this.preferredUnits = preferredUnits;
    }

    public String getQualityTags() {
        return qualityTags;
    }

    public void setQualityTags(String qualityTags) {
        this.qualityTags = qualityTags;
    }

    public String getTargetSegmentHint() {
        return targetSegmentHint;
    }

    public void setTargetSegmentHint(String targetSegmentHint) {
        this.targetSegmentHint = targetSegmentHint;
    }

    public BigDecimal getMaxAcceptableDiscountPct() {
        return maxAcceptableDiscountPct;
    }

    public void setMaxAcceptableDiscountPct(BigDecimal maxAcceptableDiscountPct) {
        this.maxAcceptableDiscountPct = maxAcceptableDiscountPct;
    }

    public String getSeasonalFocus() {
        return seasonalFocus;
    }

    public void setSeasonalFocus(String seasonalFocus) {
        this.seasonalFocus = seasonalFocus;
    }

    public String getSurplusCategories() {
        return surplusCategories;
    }

    public void setSurplusCategories(String surplusCategories) {
        this.surplusCategories = surplusCategories;
    }

    public boolean isAutoApplyDemandBrief() {
        return autoApplyDemandBrief;
    }

    public void setAutoApplyDemandBrief(boolean autoApplyDemandBrief) {
        this.autoApplyDemandBrief = autoApplyDemandBrief;
    }

    public String getSanitizedNote() {
        return sanitizedNote;
    }

    public void setSanitizedNote(String sanitizedNote) {
        this.sanitizedNote = sanitizedNote;
    }

    public String getOpaqueAgentKey() {
        return opaqueAgentKey;
    }

    public void setOpaqueAgentKey(String opaqueAgentKey) {
        this.opaqueAgentKey = opaqueAgentKey;
    }

    public int getRotationNonce() {
        return rotationNonce;
    }

    public void setRotationNonce(int rotationNonce) {
        this.rotationNonce = rotationNonce;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
