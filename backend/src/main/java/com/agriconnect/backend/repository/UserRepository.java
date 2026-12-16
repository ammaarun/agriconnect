package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    // Both queries compare lower-case values, matching the unique index
    // uq_users_email_lower we created in the V1 migration.
    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByEmail(@Param("email") String email);

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(@Param("email") String email);

    Page<User> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<User> findByRoleOrderByCreatedAtDesc(Role role, Pageable pageable);

    Page<User> findByStatusOrderByCreatedAtDesc(AccountStatus status, Pageable pageable);

    Page<User> findByRoleAndStatusOrderByCreatedAtDesc(Role role, AccountStatus status, Pageable pageable);

    long countByRole(Role role);

    long countByStatus(AccountStatus status);
}