package com.agriconnect.backend.entity;

import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactStatus;
import com.agriconnect.backend.enums.MekoArtifactType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "meko_context_artifacts")
public class MekoContextArtifact extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "context_scope", nullable = false, length = 40)
    private MekoArtifactScope contextScope;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_user_id")
    private User ownerUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_campaign_id")
    private MarketingCampaign sourceCampaign;

    @Column(name = "datapack_id", nullable = false, length = 120)
    private String datapackId;

    @Column(name = "agent_id", nullable = false, length = 120)
    private String agentId;

    @Column(name = "conversation_id", length = 120)
    private String conversationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "artifact_type", nullable = false, length = 30)
    private MekoArtifactType artifactType;

    @Column(name = "artifact_key", nullable = false, length = 160)
    private String artifactKey;

    @Column(name = "external_id", length = 160)
    private String externalId;

    @Column(name = "schema_version", nullable = false, length = 20)
    private String schemaVersion = "2.0";

    @Column(name = "content_checksum", nullable = false, length = 64)
    private String contentChecksum;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MekoArtifactStatus status = MekoArtifactStatus.ACTIVE;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public MekoArtifactScope getContextScope() {
        return contextScope;
    }

    public void setContextScope(MekoArtifactScope contextScope) {
        this.contextScope = contextScope;
    }

    public User getOwnerUser() {
        return ownerUser;
    }

    public void setOwnerUser(User ownerUser) {
        this.ownerUser = ownerUser;
    }

    public MarketingCampaign getSourceCampaign() {
        return sourceCampaign;
    }

    public void setSourceCampaign(MarketingCampaign sourceCampaign) {
        this.sourceCampaign = sourceCampaign;
    }

    public String getDatapackId() {
        return datapackId;
    }

    public void setDatapackId(String datapackId) {
        this.datapackId = datapackId;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public MekoArtifactType getArtifactType() {
        return artifactType;
    }

    public void setArtifactType(MekoArtifactType artifactType) {
        this.artifactType = artifactType;
    }

    public String getArtifactKey() {
        return artifactKey;
    }

    public void setArtifactKey(String artifactKey) {
        this.artifactKey = artifactKey;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getContentChecksum() {
        return contentChecksum;
    }

    public void setContentChecksum(String contentChecksum) {
        this.contentChecksum = contentChecksum;
    }

    public MekoArtifactStatus getStatus() {
        return status;
    }

    public void setStatus(MekoArtifactStatus status) {
        this.status = status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public void setLastAttemptAt(Instant lastAttemptAt) {
        this.lastAttemptAt = lastAttemptAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
