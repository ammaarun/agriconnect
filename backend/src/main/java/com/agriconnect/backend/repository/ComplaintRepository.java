package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Complaint;
import com.agriconnect.backend.enums.ComplaintStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface ComplaintRepository extends JpaRepository<Complaint, UUID> {

    @EntityGraph(attributePaths = {"user", "order", "resolvedBy"})
    Page<Complaint> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "order", "resolvedBy"})
    Page<Complaint> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"user", "order", "resolvedBy"})
    Page<Complaint> findByStatusOrderByCreatedAtDesc(ComplaintStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "order", "resolvedBy"})
    Optional<Complaint> findWithDetailsById(UUID id);

    long countByStatusIn(Collection<ComplaintStatus> statuses);

    long countByUserIdAndStatusIn(UUID userId, Collection<ComplaintStatus> statuses);
}
