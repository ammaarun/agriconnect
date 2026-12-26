package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.MekoContextArtifact;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoArtifactStatus;
import com.agriconnect.backend.enums.MekoArtifactType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MekoContextArtifactRepository extends JpaRepository<MekoContextArtifact, UUID> {

    Optional<MekoContextArtifact> findByContextScopeAndDatapackIdAndAgentIdAndArtifactTypeAndArtifactKeyAndStatus(
            MekoArtifactScope contextScope,
            String datapackId,
            String agentId,
            MekoArtifactType artifactType,
            String artifactKey,
            MekoArtifactStatus status);

    List<MekoContextArtifact> findByContextScopeAndStatus(
            MekoArtifactScope contextScope,
            MekoArtifactStatus status);

    List<MekoContextArtifact> findByOwnerUserIdAndContextScopeAndStatus(
            UUID ownerUserId,
            MekoArtifactScope contextScope,
            MekoArtifactStatus status);

    List<MekoContextArtifact> findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(
            Collection<MekoArtifactStatus> statuses,
            Instant cutoff);

    List<MekoContextArtifact> findByStatusInAndRetryCountLessThanOrderByLastAttemptAtAsc(
            Collection<MekoArtifactStatus> statuses,
            int maxRetries);
}
