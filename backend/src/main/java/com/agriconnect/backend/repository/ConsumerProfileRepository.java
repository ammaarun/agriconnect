package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.ConsumerProfile;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ConsumerProfileRepository extends JpaRepository<ConsumerProfile, UUID> {

    @EntityGraph(attributePaths = "user")
    Optional<ConsumerProfile> findByUserId(UUID userId);
}