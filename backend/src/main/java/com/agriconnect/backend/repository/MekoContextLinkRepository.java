package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.enums.MekoContextScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MekoContextLinkRepository extends JpaRepository<MekoContextLink, UUID> {

    Optional<MekoContextLink> findByUserIdAndContextScope(UUID userId, MekoContextScope contextScope);
}
