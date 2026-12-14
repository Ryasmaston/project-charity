package com.example.project_charity.repository;

import com.example.project_charity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByAuth0Id(String auth0Id);

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    // Everything this user has ever donated, in pence (0 if nothing): their giver tier (GiverTierThresholds).
    // Here rather than in TransactionRepository so the shared header (NavModelAdvice) needs no other repository.
    @Query("SELECT COALESCE(SUM(t.amountPence), 0) FROM Transaction t WHERE t.user.id = :userId")
    long totalGivenPence(@Param("userId") Long userId);
}
