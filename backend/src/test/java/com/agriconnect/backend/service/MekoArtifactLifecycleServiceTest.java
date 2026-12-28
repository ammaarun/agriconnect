package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.entity.MekoContextArtifact;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactStatus;
import com.agriconnect.backend.enums.MekoArtifactType;
import com.agriconnect.backend.repository.MarketingCampaignRepository;
import com.agriconnect.backend.repository.MekoContextArtifactRepository;
import com.agriconnect.backend.repository.SearchTopicDailyCountRepository;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.impl.MekoArtifactLifecycleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MekoArtifactLifecycleServiceTest {

    @Mock
    private MekoContextArtifactRepository artifactRepository;
    @Mock
    private UserContextPreferenceRepository preferenceRepository;
    @Mock
    private SearchTopicDailyCountRepository searchTopicRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MarketingCampaignRepository campaignRepository;
    @Mock
    private MekoGateway mekoGateway;

    private MekoArtifactLifecycleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MekoArtifactLifecycleServiceImpl(
                artifactRepository,
                preferenceRepository,
                searchTopicRepository,
                userRepository,
                campaignRepository,
                mekoGateway,
                new PiiSanitizerService(),
                5);
        lenient().when(artifactRepository.saveAndFlush(any(MekoContextArtifact.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void failedRemoteDeleteMovesArtifactToDeleteFailedAndRecoversOnRetry() {
        MekoContextArtifact artifact = new MekoContextArtifact();
        artifact.setContextScope(MekoArtifactScope.SHARED_BRIDGE);
        artifact.setDatapackId("cd68a915-42d8-4d82-b12f-02b699d56c38");
        artifact.setAgentId("agriconnect-context-bridge");
        artifact.setConversationId("conv-old-123");
        artifact.setArtifactType(MekoArtifactType.KB_DOCUMENT);
        artifact.setArtifactKey("agriconnect-demand-brief-v2-2026-12-25.md");
        artifact.setExternalId("doc-99");
        artifact.setContentChecksum("abc123");
        artifact.setStatus(MekoArtifactStatus.ACTIVE);
        artifact.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(artifactRepository.findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(anyCollection(), any(Instant.class)))
                .thenReturn(List.of(artifact))
                .thenReturn(List.of());
        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenReturn(List.of(artifact))
                .thenReturn(List.of(artifact));

        when(mekoGateway.deleteKnowledgeBaseDocument(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-context-bridge", "conv-old-123", "doc-99"))
                .thenReturn(new MekoGateway.MekoDeleteResult(false, false, "conv-old-123", "DELETE_FAILED",
                        "Transient 503 for user owner@secret.com"))
                .thenReturn(new MekoGateway.MekoDeleteResult(true, false, "conv-new-456", "DELETED", "Deleted"));

        // First attempt: expired ACTIVE moves to DELETE_PENDING, delete fails -> stays DELETE_FAILED (never EXPIRED)
        ArtifactReconcileReportResponse first = service.reconcileAndExpireStaleArtifacts(true);
        assertThat(first.markedExpiredCount()).isEqualTo(1);
        assertThat(first.failedDeleteCount()).isEqualTo(1);
        assertThat(first.confirmedDeletedCount()).isZero();
        assertThat(artifact.getStatus()).isEqualTo(MekoArtifactStatus.DELETE_FAILED);
        assertThat(artifact.getRetryCount()).isEqualTo(1);
        assertThat(artifact.getLastError()).doesNotContain("owner@secret.com").contains("[REDACTED_EMAIL]");

        // Second attempt: recovers, persists refreshed conversation_id, transitions to EXPIRED
        ArtifactReconcileReportResponse second = service.reconcileAndExpireStaleArtifacts(true);
        assertThat(second.confirmedDeletedCount()).isEqualTo(1);
        assertThat(artifact.getStatus()).isEqualTo(MekoArtifactStatus.EXPIRED);
        assertThat(artifact.getConversationId()).isEqualTo("conv-new-456");
        assertThat(artifact.getLastError()).isNull();
    }

    @Test
    void reconcilesMissingExternalIdBeforeDeletingMemory() {
        MekoContextArtifact memArtifact = new MekoContextArtifact();
        memArtifact.setContextScope(MekoArtifactScope.FARM_MARKETING);
        memArtifact.setDatapackId("cd68a915-42d8-4d82-b12f-02b699d56c38");
        memArtifact.setAgentId("farm-1234567890abcdef");
        memArtifact.setConversationId("conv-farm-1");
        memArtifact.setArtifactType(MekoArtifactType.MEMORY);
        memArtifact.setArtifactKey("campaign-cycle-1");
        memArtifact.setExternalId(null);
        memArtifact.setContentChecksum("chk");
        memArtifact.setStatus(MekoArtifactStatus.DELETE_PENDING);
        memArtifact.setExpiresAt(Instant.now().minus(5, ChronoUnit.MINUTES));

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(artifactRepository.findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(anyCollection(), any(Instant.class)))
                .thenReturn(List.of());
        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenReturn(List.of(memArtifact));
        when(mekoGateway.listMemories(
                eq("cd68a915-42d8-4d82-b12f-02b699d56c38"),
                eq("farm-1234567890abcdef"),
                eq("conv-farm-1"),
                anyInt(), anyInt()))
                .thenReturn(List.of(new MekoGateway.MekoMemoryHit("mem-resolved-88", "Plan for campaign-cycle-1")));
        when(mekoGateway.deleteMemory(
                "cd68a915-42d8-4d82-b12f-02b699d56c38",
                "farm-1234567890abcdef",
                "conv-farm-1",
                "mem-resolved-88"))
                .thenReturn(new MekoGateway.MekoDeleteResult(true, false, "conv-farm-1", "DELETED", "Deleted"));

        ArtifactReconcileReportResponse report = service.reconcileAndExpireStaleArtifacts(true);

        assertThat(report.confirmedDeletedCount()).isEqualTo(1);
        assertThat(memArtifact.getExternalId()).isEqualTo("mem-resolved-88");
        assertThat(memArtifact.getStatus()).isEqualTo(MekoArtifactStatus.EXPIRED);
        verify(mekoGateway).deleteMemory(
                "cd68a915-42d8-4d82-b12f-02b699d56c38",
                "farm-1234567890abcdef",
                "conv-farm-1",
                "mem-resolved-88");
    }

    @Test
    void exponentialBackoffFollowsScheduleAndCapsAtOneHour() {
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(1)).isEqualTo(120L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(2)).isEqualTo(240L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(3)).isEqualTo(480L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(4)).isEqualTo(960L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(5)).isEqualTo(1920L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(6)).isEqualTo(3600L);
        assertThat(MekoArtifactLifecycleServiceImpl.computeBackoffSeconds(10)).isEqualTo(3600L);
    }

    @Test
    void scheduledSweepSkipsItemsNotDueYetWhileForceImmediateOverridesBackoffAndSucceeds() {
        MekoContextArtifact backoffArtifact = new MekoContextArtifact();
        backoffArtifact.setContextScope(MekoArtifactScope.SHARED_BRIDGE);
        backoffArtifact.setDatapackId("cd68a915-42d8-4d82-b12f-02b699d56c38");
        backoffArtifact.setAgentId("agriconnect-context-bridge");
        backoffArtifact.setConversationId("conv-backoff");
        backoffArtifact.setArtifactType(MekoArtifactType.KB_DOCUMENT);
        backoffArtifact.setArtifactKey("doc-backoff.md");
        backoffArtifact.setExternalId("doc-1");
        backoffArtifact.setContentChecksum("chk");
        backoffArtifact.setStatus(MekoArtifactStatus.DELETE_FAILED);
        backoffArtifact.setRetryCount(1);
        backoffArtifact.setLastAttemptAt(Instant.now().minus(30, ChronoUnit.SECONDS));
        backoffArtifact.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(artifactRepository.findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(anyCollection(), any(Instant.class)))
                .thenReturn(List.of());
        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenReturn(List.of(backoffArtifact));

        // 1. forceImmediate=false skips because 120s backoff has not elapsed yet
        ArtifactReconcileReportResponse skippedReport = service.reconcileAndExpireStaleArtifacts(false);
        assertThat(skippedReport.confirmedDeletedCount()).isZero();
        assertThat(skippedReport.failedDeleteCount()).isZero();
        verify(mekoGateway, never()).deleteKnowledgeBaseDocument(any(), any(), any(), any());

        // 2. forceImmediate=true bypasses backoff and confirms deletion cleanly
        when(mekoGateway.deleteKnowledgeBaseDocument(
                "cd68a915-42d8-4d82-b12f-02b699d56c38", "agriconnect-context-bridge", "conv-backoff", "doc-1"))
                .thenReturn(new MekoGateway.MekoDeleteResult(true, false, "conv-backoff", "DELETED", "Deleted"));

        ArtifactReconcileReportResponse forcedReport = service.reconcileAndExpireStaleArtifacts(true);
        assertThat(forcedReport.confirmedDeletedCount()).isEqualTo(1);
        assertThat(backoffArtifact.getStatus()).isEqualTo(MekoArtifactStatus.EXPIRED);
    }

    @Test
    void retryExhaustionStopsAfterMaxRetriesAndSkipsRetryCountAtOrAboveLimit() {
        MekoContextArtifact exhausted = new MekoContextArtifact();
        exhausted.setContextScope(MekoArtifactScope.FARM_MARKETING);
        exhausted.setDatapackId("cd68a915-42d8-4d82-b12f-02b699d56c38");
        exhausted.setAgentId("farm-key");
        exhausted.setConversationId("conv-exhaust");
        exhausted.setArtifactType(MekoArtifactType.MEMORY);
        exhausted.setArtifactKey("mem-exhaust");
        exhausted.setExternalId("mem-55");
        exhausted.setContentChecksum("chk");
        exhausted.setStatus(MekoArtifactStatus.DELETE_PENDING);
        exhausted.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(artifactRepository.findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(anyCollection(), any(Instant.class)))
                .thenReturn(List.of());
        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenReturn(List.of(exhausted));
        when(mekoGateway.deleteMemory(any(), any(), any(), eq("mem-55")))
                .thenReturn(new MekoGateway.MekoDeleteResult(false, false, "conv-exhaust", "DELETE_FAILED", "503"));

        for (int attempt = 1; attempt <= 5; attempt++) {
            ArtifactReconcileReportResponse rep = service.reconcileAndExpireStaleArtifacts(true);
            assertThat(rep.failedDeleteCount()).isEqualTo(1);
            assertThat(rep.confirmedDeletedCount()).isZero();
            assertThat(exhausted.getStatus()).isEqualTo(MekoArtifactStatus.DELETE_FAILED);
            assertThat(exhausted.getRetryCount()).isEqualTo(attempt);
        }

        // Once retryCount >= maxDeleteRetries (5), even if returned, zero further external deletes happen
        ArtifactReconcileReportResponse afterLimit = service.reconcileAndExpireStaleArtifacts(true);
        assertThat(afterLimit.failedDeleteCount()).isZero();
        assertThat(afterLimit.confirmedDeletedCount()).isZero();
        verify(mekoGateway, times(5)).deleteMemory(any(), any(), any(), eq("mem-55"));
    }

    @Test
    void remoteHttpRunsOutsideTransactionAndConcurrentSweepsPreventDuplicateDelete() throws Exception {
        AtomicBoolean txActive = new AtomicBoolean(false);
        AtomicBoolean txActiveDuringRemoteDelete = new AtomicBoolean(true);

        TransactionOperations trackingTx = new TransactionOperations() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                txActive.set(true);
                try {
                    return action.doInTransaction(new SimpleTransactionStatus());
                } finally {
                    txActive.set(false);
                }
            }
        };

        MekoArtifactLifecycleServiceImpl txTrackedService = new MekoArtifactLifecycleServiceImpl(
                artifactRepository, preferenceRepository, searchTopicRepository,
                userRepository, campaignRepository, mekoGateway, new PiiSanitizerService(), 5, trackingTx);

        UUID artifactId = UUID.randomUUID();
        MekoContextArtifact item = new MekoContextArtifact();
        item.setContextScope(MekoArtifactScope.FARM_MARKETING);
        item.setDatapackId("dp-1");
        item.setAgentId("farm-1");
        item.setConversationId("conv-1");
        item.setArtifactType(MekoArtifactType.MEMORY);
        item.setArtifactKey("mem-tx-1");
        item.setExternalId("ext-tx-1");
        item.setContentChecksum("chk");
        item.setStatus(MekoArtifactStatus.DELETE_PENDING);
        item.setExpiresAt(Instant.now().minus(5, ChronoUnit.MINUTES));

        when(mekoGateway.isConfigured()).thenReturn(true);
        when(artifactRepository.findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(anyCollection(), any(Instant.class)))
                .thenReturn(List.of());
        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenAnswer(inv -> item.getStatus() == MekoArtifactStatus.EXPIRED ? List.of() : List.of(item));

        CountDownLatch insideRemoteCall = new CountDownLatch(1);
        CountDownLatch releaseRemoteCall = new CountDownLatch(1);
        when(mekoGateway.deleteMemory("dp-1", "farm-1", "conv-1", "ext-tx-1"))
                .thenAnswer(inv -> {
                    txActiveDuringRemoteDelete.set(txActive.get());
                    insideRemoteCall.countDown();
                    releaseRemoteCall.await(5, TimeUnit.SECONDS);
                    return new MekoGateway.MekoDeleteResult(true, false, "conv-1", "DELETED", "Deleted");
                });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ArtifactReconcileReportResponse> firstSweep =
                    pool.submit(() -> txTrackedService.reconcileAndExpireStaleArtifacts(false));
            assertThat(insideRemoteCall.await(5, TimeUnit.SECONDS)).isTrue();

            // Concurrent scheduled sweep skips cleanly when lock is held -> 0 duplicate external deletes
            ArtifactReconcileReportResponse concurrentScheduled =
                    txTrackedService.reconcileAndExpireStaleArtifacts(false);
            assertThat(concurrentScheduled.confirmedDeletedCount()).isZero();

            // Concurrent forced sweep waits on lock until first commits EXPIRED, then sees empty queue -> 0 duplicates
            Future<ArtifactReconcileReportResponse> concurrentForced =
                    pool.submit(() -> txTrackedService.reconcileAndExpireStaleArtifacts(true));

            releaseRemoteCall.countDown();
            ArtifactReconcileReportResponse firstResult = firstSweep.get(5, TimeUnit.SECONDS);
            ArtifactReconcileReportResponse forcedResult = concurrentForced.get(5, TimeUnit.SECONDS);

            assertThat(txActiveDuringRemoteDelete.get()).isFalse();
            assertThat(firstResult.confirmedDeletedCount()).isEqualTo(1);
            assertThat(forcedResult.confirmedDeletedCount()).isZero();
            assertThat(item.getStatus()).isEqualTo(MekoArtifactStatus.EXPIRED);
            verify(mekoGateway, times(1)).deleteMemory("dp-1", "farm-1", "conv-1", "ext-tx-1");
        } finally {
            pool.shutdownNow();
        }

        // Recheck latest DB row by ID prevents stale write from overwriting EXPIRED status
        MekoContextArtifact staleWithId = org.mockito.Mockito.spy(new MekoContextArtifact());
        when(staleWithId.getId()).thenReturn(artifactId);
        staleWithId.setContextScope(MekoArtifactScope.FARM_MARKETING);
        staleWithId.setDatapackId("dp-2");
        staleWithId.setAgentId("farm-2");
        staleWithId.setArtifactType(MekoArtifactType.MEMORY);
        staleWithId.setArtifactKey("mem-recheck");
        staleWithId.setExternalId("ext-recheck");
        staleWithId.setContentChecksum("chk");
        staleWithId.setStatus(MekoArtifactStatus.DELETE_PENDING);
        staleWithId.setExpiresAt(Instant.now().minus(5, ChronoUnit.MINUTES));

        MekoContextArtifact alreadyExpiredInDb = new MekoContextArtifact();
        alreadyExpiredInDb.setStatus(MekoArtifactStatus.EXPIRED);

        when(artifactRepository.findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(anyCollection(), eq(5)))
                .thenReturn(List.of(staleWithId));
        when(mekoGateway.deleteMemory("dp-2", "farm-2", null, "ext-recheck"))
                .thenReturn(new MekoGateway.MekoDeleteResult(false, false, "", "ERR", "Should not overwrite EXPIRED"));
        when(artifactRepository.findById(artifactId)).thenReturn(Optional.of(alreadyExpiredInDb));

        ArtifactReconcileReportResponse recheckReport = txTrackedService.reconcileAndExpireStaleArtifacts(true);
        assertThat(recheckReport.confirmedDeletedCount()).isZero();
        assertThat(recheckReport.failedDeleteCount()).isZero();
        assertThat(alreadyExpiredInDb.getStatus()).isEqualTo(MekoArtifactStatus.EXPIRED);
    }
}
