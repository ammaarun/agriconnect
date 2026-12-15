package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Address;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AddressRepository extends JpaRepository<Address, UUID> {

    List<Address> findByUserIdOrderByDefaultAddressDescCreatedAtDesc(UUID userId);

    Optional<Address> findByUserIdAndDefaultAddressTrue(UUID userId);

    long countByUserId(UUID userId);
}
