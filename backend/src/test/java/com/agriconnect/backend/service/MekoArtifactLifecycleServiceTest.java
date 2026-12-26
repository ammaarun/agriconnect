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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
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
        when(artifactRepository.saveAndFlush(any(MekoContextArtifact.class)))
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
}
