package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.dto.MekoArtifactSummaryResponse;
import com.agriconnect.backend.entity.MarketingCampaign;
import com.agriconnect.backend.entity.MekoContextArtifact;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactStatus;
import com.agriconnect.backend.enums.MekoArtifactType;
import com.agriconnect.backend.repository.MarketingCampaignRepository;
import com.agriconnect.backend.repository.MekoContextArtifactRepository;
import com.agriconnect.backend.repository.SearchTopicDailyCountRepository;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.MekoArtifactLifecycleService;
import com.agriconnect.backend.service.MekoGateway;
import com.agriconnect.backend.service.PiiSanitizerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class MekoArtifactLifecycleServiceImpl implements MekoArtifactLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(MekoArtifactLifecycleServiceImpl.class);
    private static final List<MekoArtifactStatus> DELETION_QUEUE_STATUSES =
            List.of(MekoArtifactStatus.SUPERSEDED, MekoArtifactStatus.DELETE_PENDING, MekoArtifactStatus.DELETE_FAILED);

    private final MekoContextArtifactRepository artifactRepository;
    private final UserContextPreferenceRepository userContextPreferenceRepository;
    private final SearchTopicDailyCountRepository searchTopicDailyCountRepository;
    private final UserRepository userRepository;
    private final MarketingCampaignRepository campaignRepository;
    private final MekoGateway mekoGateway;
    private final PiiSanitizerService piiSanitizerService;
    private final int maxDeleteRetries;

    public MekoArtifactLifecycleServiceImpl(
            MekoContextArtifactRepository artifactRepository,
            UserContextPreferenceRepository userContextPreferenceRepository,
            SearchTopicDailyCountRepository searchTopicDailyCountRepository,
            UserRepository userRepository,
            MarketingCampaignRepository campaignRepository,
            MekoGateway mekoGateway,
            PiiSanitizerService piiSanitizerService,
            @Value("${app.meko.lifecycle.max-delete-retries:5}") int maxDeleteRetries) {
        this.artifactRepository = artifactRepository;
        this.userContextPreferenceRepository = userContextPreferenceRepository;
        this.searchTopicDailyCountRepository = searchTopicDailyCountRepository;
        this.userRepository = userRepository;
        this.campaignRepository = campaignRepository;
        this.mekoGateway = mekoGateway;
        this.piiSanitizerService = piiSanitizerService;
        this.maxDeleteRetries = Math.max(1, maxDeleteRetries);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MekoContextArtifact> findActiveArtifact(MekoArtifactScope scope,
                                                            String datapackId,
                                                            String agentId,
                                                            MekoArtifactType type,
                                                            String artifactKey) {
        return artifactRepository.findByContextScopeAndDatapackIdAndAgentIdAndArtifactTypeAndArtifactKeyAndStatus(
                scope, datapackId, agentId, type, artifactKey, MekoArtifactStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MekoArtifactSummaryResponse> listArtifacts(MekoArtifactScope scope) {
        List<MekoContextArtifact> list = scope != null
                ? artifactRepository.findAll().stream()
                        .filter(a -> a.getContextScope() == scope)
                        .toList()
                : artifactRepository.findAll();
        return list.stream()
                .sorted((a, b) -> b.getUpdatedAt().compareTo(a.getUpdatedAt()))
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional
    public MekoContextArtifact recordActiveArtifact(MekoArtifactScope scope,
                                                    UUID ownerUserId,
                                                    UUID sourceCampaignId,
                                                    String datapackId,
                                                    String agentId,
                                                    String conversationId,
                                                    MekoArtifactType artifactType,
                                                    String artifactKey,
                                                    String externalId,
                                                    String schemaVersion,
                                                    String contentChecksum,
                                                    Instant expiresAt) {
        Optional<MekoContextArtifact> existingActive =
                artifactRepository.findByContextScopeAndDatapackIdAndAgentIdAndArtifactTypeAndArtifactKeyAndStatus(
                        scope, datapackId, agentId, artifactType, artifactKey, MekoArtifactStatus.ACTIVE);
        if (existingActive.isPresent()) {
            MekoContextArtifact prior = existingActive.get();
            prior.setStatus(MekoArtifactStatus.SUPERSEDED);
            prior.setExpiresAt(Instant.now());
            artifactRepository.saveAndFlush(prior);
        }

        User owner = ownerUserId != null ? userRepository.findById(ownerUserId).orElse(null) : null;
        MarketingCampaign campaign = sourceCampaignId != null
                ? campaignRepository.findById(sourceCampaignId).orElse(null) : null;

        MekoContextArtifact artifact = new MekoContextArtifact();
        artifact.setContextScope(scope);
        artifact.setOwnerUser(owner);
        artifact.setSourceCampaign(campaign);
        artifact.setDatapackId(datapackId);
        artifact.setAgentId(agentId);
        artifact.setConversationId(blankToNull(conversationId));
        artifact.setArtifactType(artifactType);
        artifact.setArtifactKey(artifactKey);
        artifact.setExternalId(blankToNull(externalId));
        artifact.setSchemaVersion(schemaVersion != null && !schemaVersion.isBlank() ? schemaVersion : "2.0");
        artifact.setContentChecksum(contentChecksum);
        artifact.setStatus(MekoArtifactStatus.ACTIVE);
        artifact.setRetryCount(0);
        artifact.setExpiresAt(expiresAt);
        return artifactRepository.saveAndFlush(artifact);
    }

    @Override
    @Transactional
    public MekoContextArtifact updateActiveArtifactContent(MekoContextArtifact artifact,
                                                           String conversationId,
                                                           String contentChecksum,
                                                           Instant expiresAt) {
        if (conversationId != null && !conversationId.isBlank()) {
            artifact.setConversationId(conversationId.trim());
        }
        artifact.setContentChecksum(contentChecksum);
        artifact.setExpiresAt(expiresAt);
        artifact.setLastError(null);
        return artifactRepository.saveAndFlush(artifact);
    }

    @Override
    @Transactional
    public int markSupersededExcept(MekoArtifactScope scope,
                                    String datapackId,
                                    String agentId,
                                    MekoArtifactType artifactType,
                                    String keepArtifactKey) {
        List<MekoContextArtifact> actives = artifactRepository.findByContextScopeAndStatus(scope, MekoArtifactStatus.ACTIVE);
        Instant now = Instant.now();
        int count = 0;
        for (MekoContextArtifact artifact : actives) {
            if (artifact.getArtifactType() == artifactType
                    && datapackId.equals(artifact.getDatapackId())
                    && agentId.equals(artifact.getAgentId())
                    && !artifact.getArtifactKey().equals(keepArtifactKey)) {
                artifact.setStatus(MekoArtifactStatus.DELETE_PENDING);
                artifact.setExpiresAt(now);
                artifactRepository.saveAndFlush(artifact);
                count++;
            }
        }
        return count;
    }

    @Override
    @Transactional
    public int queueOwnerArtifactsForDeletion(UUID ownerUserId, MekoArtifactScope scope) {
        List<MekoContextArtifact> actives = artifactRepository.findByOwnerUserIdAndContextScopeAndStatus(
                ownerUserId, scope, MekoArtifactStatus.ACTIVE);
        Instant now = Instant.now();
        int count = 0;
        for (MekoContextArtifact artifact : actives) {
            artifact.setStatus(MekoArtifactStatus.DELETE_PENDING);
            artifact.setExpiresAt(now);
            artifactRepository.saveAndFlush(artifact);
            count++;
        }
        return count;
    }

    @Override
    @Transactional
    public ArtifactReconcileReportResponse reconcileAndExpireStaleArtifacts(boolean forceImmediate) {
        Instant now = Instant.now();

        List<MekoContextArtifact> expiredActives = artifactRepository
                .findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(List.of(MekoArtifactStatus.ACTIVE), now);
        int markedExpiredCount = 0;
        for (MekoContextArtifact active : expiredActives) {
            active.setStatus(MekoArtifactStatus.DELETE_PENDING);
            artifactRepository.saveAndFlush(active);
            markedExpiredCount++;
        }

        List<MekoContextArtifact> candidates = artifactRepository
                .findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(DELETION_QUEUE_STATUSES, maxDeleteRetries);

        int confirmedDeletedCount = 0;
        int failedDeleteCount = 0;

        for (MekoContextArtifact artifact : candidates) {
            if (!forceImmediate && !isRetryDue(artifact, now)) {
                continue;
            }
            boolean deleted = processSingleArtifactDeletion(artifact, now);
            if (deleted) {
                confirmedDeletedCount++;
            } else {
                failedDeleteCount++;
            }
        }

        int purgedPrefs = userContextPreferenceRepository.deleteByExpiresAtBefore(now);
        int purgedTopics = searchTopicDailyCountRepository.deleteByBucketDateBefore(
                LocalDate.now(ZoneOffset.UTC).minusDays(30));

        return new ArtifactReconcileReportResponse(
                markedExpiredCount,
                confirmedDeletedCount,
                failedDeleteCount,
                purgedPrefs,
                purgedTopics);
    }

    private boolean isRetryDue(MekoContextArtifact artifact, Instant now) {
        if (artifact.getStatus() != MekoArtifactStatus.DELETE_FAILED || artifact.getLastAttemptAt() == null) {
            return true;
        }
        long backoffSeconds = Math.min(3600L, 60L * (1L << Math.min(6, artifact.getRetryCount())));
        return artifact.getLastAttemptAt().plus(backoffSeconds, ChronoUnit.SECONDS).isBefore(now);
    }

    private boolean processSingleArtifactDeletion(MekoContextArtifact artifact, Instant now) {
        artifact.setLastAttemptAt(now);

        if (!mekoGateway.isConfigured()) {
            if (artifact.getExternalId() == null || artifact.getExternalId().isBlank()) {
                artifact.setStatus(MekoArtifactStatus.EXPIRED);
                artifact.setLastError(null);
                artifactRepository.saveAndFlush(artifact);
                return true;
            }
            return recordFailure(artifact, "Meko gateway is not configured for remote artifact deletion");
        }

        try {
            String externalId = resolveExternalIdIfMissing(artifact);
            if (externalId == null || externalId.isBlank()) {
                return recordFailure(artifact, "Unresolved Meko external_id for " + artifact.getArtifactKey());
            }
            artifact.setExternalId(externalId);

            MekoGateway.MekoDeleteResult deleteResult = artifact.getArtifactType() == MekoArtifactType.KB_DOCUMENT
                    ? mekoGateway.deleteKnowledgeBaseDocument(
                            artifact.getDatapackId(), artifact.getAgentId(), artifact.getConversationId(), externalId)
                    : mekoGateway.deleteMemory(
                            artifact.getDatapackId(), artifact.getAgentId(), artifact.getConversationId(), externalId);

            if (deleteResult != null && deleteResult.conversationId() != null && !deleteResult.conversationId().isBlank()) {
                artifact.setConversationId(deleteResult.conversationId().trim());
            }

            if (deleteResult != null && (deleteResult.deleted() || deleteResult.alreadyAbsent())) {
                artifact.setStatus(MekoArtifactStatus.EXPIRED);
                artifact.setLastError(null);
                artifactRepository.saveAndFlush(artifact);
                return true;
            }
            String errMsg = deleteResult != null ? deleteResult.message() : "Null deletion response from Meko gateway";
            return recordFailure(artifact, errMsg);
        } catch (Exception ex) {
            log.warn("Artifact deletion failed for {} ({}): {}", artifact.getId(), artifact.getArtifactKey(), ex.getMessage());
            return recordFailure(artifact, ex.getMessage());
        }
    }

    private String resolveExternalIdIfMissing(MekoContextArtifact artifact) {
        if (artifact.getExternalId() != null && !artifact.getExternalId().isBlank()) {
            return artifact.getExternalId();
        }
        if (artifact.getArtifactType() == MekoArtifactType.KB_DOCUMENT) {
            List<MekoGateway.MekoContextHit> hits = mekoGateway.searchKnowledgeBase(
                    artifact.getDatapackId(), artifact.getAgentId(), artifact.getArtifactKey(), 5);
            if (hits != null && hits.size() == 1 && hits.getFirst().id() != null && !hits.getFirst().id().isBlank()) {
                return hits.getFirst().id();
            }
        } else {
            List<MekoGateway.MekoMemoryHit> memories = mekoGateway.listMemories(
                    artifact.getDatapackId(), artifact.getAgentId(), artifact.getConversationId(), 1, 50);
            if (memories != null) {
                for (MekoGateway.MekoMemoryHit hit : memories) {
                    if (hit.text() != null && hit.text().contains(artifact.getArtifactKey())
                            && hit.id() != null && !hit.id().isBlank()) {
                        return hit.id();
                    }
                }
            }
        }
        return null;
    }

    private boolean recordFailure(MekoContextArtifact artifact, String rawError) {
        artifact.setStatus(MekoArtifactStatus.DELETE_FAILED);
        artifact.setRetryCount(artifact.getRetryCount() + 1);
        String sanitized = piiSanitizerService.sanitize(rawError != null ? rawError : "Unknown error");
        artifact.setLastError(sanitized.length() > 480 ? sanitized.substring(0, 480) : sanitized);
        artifactRepository.saveAndFlush(artifact);
        return false;
    }

    private MekoArtifactSummaryResponse toSummary(MekoContextArtifact a) {
        return new MekoArtifactSummaryResponse(
                a.getId(),
                a.getContextScope().name(),
                a.getArtifactType().name(),
                a.getArtifactKey(),
                a.getDatapackId(),
                a.getAgentId(),
                a.getConversationId(),
                a.getExternalId(),
                a.getSchemaVersion(),
                a.getStatus().name(),
                a.getRetryCount(),
                a.getLastError(),
                a.getExpiresAt(),
                a.getUpdatedAt());
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
