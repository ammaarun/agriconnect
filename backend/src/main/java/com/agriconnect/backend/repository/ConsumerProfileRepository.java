package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.ConsumerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ConsumerProfileRepository extends JpaRepository<ConsumerProfile, UUID> {

    Optional<ConsumerProfile> findByUserId(UUID userId);
}