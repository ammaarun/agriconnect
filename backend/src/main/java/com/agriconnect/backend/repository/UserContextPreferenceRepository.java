package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.UserContextPreference;
import com.agriconnect.backend.enums.MekoContextScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface UserContextPreferenceRepository extends JpaRepository<UserContextPreference, UUID> {

    Optional<UserContextPreference> findByUserIdAndContextScope(UUID userId, MekoContextScope contextScope);

    Optional<UserContextPreference> findByUserIdAndContextScopeAndExpiresAtAfter(
            UUID userId, MekoContextScope contextScope, Instant now);

    int deleteByExpiresAtBefore(Instant cutoff);
}
