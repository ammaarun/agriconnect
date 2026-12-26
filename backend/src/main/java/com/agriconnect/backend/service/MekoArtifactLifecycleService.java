package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ArtifactReconcileReportResponse;
import com.agriconnect.backend.dto.MekoArtifactSummaryResponse;
import com.agriconnect.backend.entity.MekoContextArtifact;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MekoArtifactLifecycleService {

    Optional<MekoContextArtifact> findActiveArtifact(MekoArtifactScope scope,
                                                     String datapackId,
                                                     String agentId,
                                                     MekoArtifactType type,
                                                     String artifactKey);

    List<MekoArtifactSummaryResponse> listArtifacts(MekoArtifactScope scope);

    MekoContextArtifact recordActiveArtifact(MekoArtifactScope scope,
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
                                             Instant expiresAt);

    MekoContextArtifact updateActiveArtifactContent(MekoContextArtifact artifact,
                                                    String conversationId,
                                                    String contentChecksum,
                                                    Instant expiresAt);

    int markSupersededExcept(MekoArtifactScope scope,
                             String datapackId,
                             String agentId,
                             MekoArtifactType artifactType,
                             String keepArtifactKey);

    int queueOwnerArtifactsForDeletion(UUID ownerUserId, MekoArtifactScope scope);

    ArtifactReconcileReportResponse reconcileAndExpireStaleArtifacts(boolean forceImmediate);
}
