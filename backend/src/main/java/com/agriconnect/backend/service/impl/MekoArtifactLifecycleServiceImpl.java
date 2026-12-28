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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class MekoArtifactLifecycleServiceImpl implements MekoArtifactLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(MekoArtifactLifecycleServiceImpl.class);
    private static final long MAX_BACKOFF_SECONDS = 3600L;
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
    private final TransactionOperations writeTx;
    private final ReentrantLock reconcileLock = new ReentrantLock();

    @Autowired
    public MekoArtifactLifecycleServiceImpl(
            MekoContextArtifactRepository artifactRepository,
            UserContextPreferenceRepository userContextPreferenceRepository,
            SearchTopicDailyCountRepository searchTopicDailyCountRepository,
            UserRepository userRepository,
            MarketingCampaignRepository campaignRepository,
            MekoGateway mekoGateway,
            PiiSanitizerService piiSanitizerService,
            PlatformTransactionManager transactionManager,
            @Value("${app.meko.lifecycle.max-delete-retries:5}") int maxDeleteRetries) {
        this(
                artifactRepository,
                userContextPreferenceRepository,
                searchTopicDailyCountRepository,
                userRepository,
                campaignRepository,
                mekoGateway,
                piiSanitizerService,
                maxDeleteRetries,
                buildWriteTemplate(transactionManager));
    }

    public MekoArtifactLifecycleServiceImpl(
            MekoContextArtifactRepository artifactRepository,
            UserContextPreferenceRepository userContextPreferenceRepository,
            SearchTopicDailyCountRepository searchTopicDailyCountRepository,
            UserRepository userRepository,
            MarketingCampaignRepository campaignRepository,
            MekoGateway mekoGateway,
            PiiSanitizerService piiSanitizerService,
            int maxDeleteRetries) {
        this(
                artifactRepository,
                userContextPreferenceRepository,
                searchTopicDailyCountRepository,
                userRepository,
                campaignRepository,
                mekoGateway,
                piiSanitizerService,
                maxDeleteRetries,
                TransactionOperations.withoutTransaction());
    }

    public MekoArtifactLifecycleServiceImpl(
            MekoContextArtifactRepository artifactRepository,
            UserContextPreferenceRepository userContextPreferenceRepository,
            SearchTopicDailyCountRepository searchTopicDailyCountRepository,
            UserRepository userRepository,
            MarketingCampaignRepository campaignRepository,
            MekoGateway mekoGateway,
            PiiSanitizerService piiSanitizerService,
            int maxDeleteRetries,
            TransactionOperations writeTx) {
        this.artifactRepository = artifactRepository;
        this.userContextPreferenceRepository = userContextPreferenceRepository;
        this.searchTopicDailyCountRepository = searchTopicDailyCountRepository;
        this.userRepository = userRepository;
        this.campaignRepository = campaignRepository;
        this.mekoGateway = mekoGateway;
        this.piiSanitizerService = piiSanitizerService;
        this.maxDeleteRetries = Math.max(1, maxDeleteRetries);
        this.writeTx = writeTx != null ? writeTx : TransactionOperations.withoutTransaction();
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
    public ArtifactReconcileReportResponse reconcileAndExpireStaleArtifacts(boolean forceImmediate) {
        if (!forceImmediate) {
            if (!reconcileLock.tryLock()) {
                log.debug("Skipping scheduled Meko reconciliation sweep because another sweep is in progress");
                return new ArtifactReconcileReportResponse(0, 0, 0, 0, 0);
            }
        } else {
            reconcileLock.lock();
        }

        try {
            Instant now = Instant.now();

            // 1. Short DB transaction: mark expired ACTIVE artifacts as DELETE_PENDING and snapshot due candidates.
            ReconcileBatch batch = writeTx.execute(status -> {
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
                List<ReconcileCandidate> dueCandidates = new ArrayList<>();
                for (MekoContextArtifact artifact : candidates) {
                    if (artifact.getRetryCount() >= maxDeleteRetries) {
                        continue;
                    }
                    if (!forceImmediate && !isRetryDue(artifact, now)) {
                        continue;
                    }
                    dueCandidates.add(ReconcileCandidate.from(artifact));
                }
                return new ReconcileBatch(markedExpiredCount, List.copyOf(dueCandidates));
            });

            int markedExpiredCount = batch != null ? batch.markedExpiredCount() : 0;
            List<ReconcileCandidate> dueCandidates = batch != null ? batch.candidates() : List.of();

            int confirmedDeletedCount = 0;
            int failedDeleteCount = 0;

            // 2. Execute external Meko HTTP operations completely outside DB transactions, then persist per artifact.
            for (ReconcileCandidate candidate : dueCandidates) {
                RemoteDeletionOutcome outcome = executeRemoteDeletion(candidate);
                Boolean persistedAsDeleted = writeTx.execute(status -> persistDeletionOutcome(candidate, outcome, now));
                if (Boolean.TRUE.equals(persistedAsDeleted)) {
                    confirmedDeletedCount++;
                } else if (Boolean.FALSE.equals(persistedAsDeleted)) {
                    failedDeleteCount++;
                }
            }

            // 3. Short DB transaction for expired preference & stale search topic cleanup.
            int[] cleanupCounts = writeTx.execute(status -> {
                int purgedPrefs = userContextPreferenceRepository.deleteByExpiresAtBefore(now);
                int purgedTopics = searchTopicDailyCountRepository.deleteByBucketDateBefore(
                        LocalDate.now(ZoneOffset.UTC).minusDays(30));
                return new int[]{purgedPrefs, purgedTopics};
            });

            int purgedPrefs = cleanupCounts != null ? cleanupCounts[0] : 0;
            int purgedTopics = cleanupCounts != null ? cleanupCounts[1] : 0;

            return new ArtifactReconcileReportResponse(
                    markedExpiredCount,
                    confirmedDeletedCount,
                    failedDeleteCount,
                    purgedPrefs,
                    purgedTopics);
        } finally {
            reconcileLock.unlock();
        }
    }

    public static long computeBackoffSeconds(int retryCount) {
        int exponent = Math.max(0, Math.min(6, retryCount));
        return Math.min(MAX_BACKOFF_SECONDS, 60L * (1L << exponent));
    }

    private boolean isRetryDue(MekoContextArtifact artifact, Instant now) {
        if (artifact.getStatus() != MekoArtifactStatus.DELETE_FAILED || artifact.getLastAttemptAt() == null) {
            return true;
        }
        long backoffSeconds = computeBackoffSeconds(artifact.getRetryCount());
        return artifact.getLastAttemptAt().plus(backoffSeconds, ChronoUnit.SECONDS).isBefore(now);
    }

    private RemoteDeletionOutcome executeRemoteDeletion(ReconcileCandidate candidate) {
        if (!mekoGateway.isConfigured()) {
            if (candidate.externalId() == null || candidate.externalId().isBlank()) {
                return new RemoteDeletionOutcome(true, null, null, null);
            }
            return new RemoteDeletionOutcome(false, candidate.externalId(), candidate.conversationId(),
                    "Meko gateway is not configured for remote artifact deletion");
        }

        try {
            String externalId = resolveExternalIdIfMissing(candidate);
            if (externalId == null || externalId.isBlank()) {
                return new RemoteDeletionOutcome(false, null, candidate.conversationId(),
                        "Unresolved Meko external_id for " + candidate.artifactKey());
            }

            MekoGateway.MekoDeleteResult deleteResult = candidate.artifactType() == MekoArtifactType.KB_DOCUMENT
                    ? mekoGateway.deleteKnowledgeBaseDocument(
                            candidate.datapackId(), candidate.agentId(), candidate.conversationId(), externalId)
                    : mekoGateway.deleteMemory(
                            candidate.datapackId(), candidate.agentId(), candidate.conversationId(), externalId);

            String updatedConvId = (deleteResult != null && deleteResult.conversationId() != null
                    && !deleteResult.conversationId().isBlank())
                    ? deleteResult.conversationId().trim()
                    : candidate.conversationId();

            if (deleteResult != null && (deleteResult.deleted() || deleteResult.alreadyAbsent())) {
                return new RemoteDeletionOutcome(true, externalId, updatedConvId, null);
            }
            String errMsg = deleteResult != null ? deleteResult.message() : "Null deletion response from Meko gateway";
            return new RemoteDeletionOutcome(false, externalId, updatedConvId, errMsg);
        } catch (Exception ex) {
            log.warn("Artifact deletion failed for {} ({}): {}", candidate.id(), candidate.artifactKey(), ex.getMessage());
            return new RemoteDeletionOutcome(false, candidate.externalId(), candidate.conversationId(), ex.getMessage());
        }
    }

    private Boolean persistDeletionOutcome(ReconcileCandidate candidate,
                                           RemoteDeletionOutcome outcome,
                                           Instant attemptTime) {
        MekoContextArtifact target = candidate.id() != null
                ? artifactRepository.findById(candidate.id()).orElse(null)
                : candidate.legacyRef();
        if (target == null) {
            return null;
        }
        // Recheck latest DB state before persisting so concurrent updates never revert EXPIRED or exceed max retries
        if (target.getStatus() == MekoArtifactStatus.EXPIRED
                || target.getStatus() == MekoArtifactStatus.ACTIVE
                || (target.getStatus() == MekoArtifactStatus.DELETE_FAILED && target.getRetryCount() >= maxDeleteRetries)) {
            return null;
        }

        target.setLastAttemptAt(attemptTime);
        if (outcome.resolvedExternalId() != null && !outcome.resolvedExternalId().isBlank()) {
            target.setExternalId(outcome.resolvedExternalId());
        }
        if (outcome.updatedConversationId() != null && !outcome.updatedConversationId().isBlank()) {
            target.setConversationId(outcome.updatedConversationId());
        }

        if (outcome.deleted()) {
            target.setStatus(MekoArtifactStatus.EXPIRED);
            target.setLastError(null);
            artifactRepository.saveAndFlush(target);
            return Boolean.TRUE;
        }

        recordFailure(target, outcome.errorMessage());
        return Boolean.FALSE;
    }

    private String resolveExternalIdIfMissing(ReconcileCandidate candidate) {
        if (candidate.externalId() != null && !candidate.externalId().isBlank()) {
            return candidate.externalId();
        }
        if (candidate.artifactType() == MekoArtifactType.KB_DOCUMENT) {
            List<MekoGateway.MekoContextHit> hits = mekoGateway.searchKnowledgeBase(
                    candidate.datapackId(), candidate.agentId(), candidate.artifactKey(), 5);
            if (hits != null && hits.size() == 1 && hits.getFirst().id() != null && !hits.getFirst().id().isBlank()) {
                return hits.getFirst().id();
            }
        } else {
            List<MekoGateway.MekoMemoryHit> memories = mekoGateway.listMemories(
                    candidate.datapackId(), candidate.agentId(), candidate.conversationId(), 1, 50);
            if (memories != null) {
                for (MekoGateway.MekoMemoryHit hit : memories) {
                    if (hit.text() != null && hit.text().contains(candidate.artifactKey())
                            && hit.id() != null && !hit.id().isBlank()) {
                        return hit.id();
                    }
                }
            }
        }
        return null;
    }

    private static TransactionOperations buildWriteTemplate(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return TransactionOperations.withoutTransaction();
        }
        return new TransactionTemplate(transactionManager);
    }

    private record ReconcileBatch(int markedExpiredCount, List<ReconcileCandidate> candidates) {
    }

    private record ReconcileCandidate(
            UUID id,
            MekoArtifactType artifactType,
            String artifactKey,
            String datapackId,
            String agentId,
            String conversationId,
            String externalId,
            MekoContextArtifact legacyRef
    ) {
        private static ReconcileCandidate from(MekoContextArtifact artifact) {
            return new ReconcileCandidate(
                    artifact.getId(),
                    artifact.getArtifactType(),
                    artifact.getArtifactKey(),
                    artifact.getDatapackId(),
                    artifact.getAgentId(),
                    artifact.getConversationId(),
                    artifact.getExternalId(),
                    artifact);
        }
    }

    private record RemoteDeletionOutcome(
            boolean deleted,
            String resolvedExternalId,
            String updatedConversationId,
            String errorMessage
    ) {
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
