package com.example.project_charity.repository;

import com.example.project_charity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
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

    // The milestones this user has reached (Milestone names), for their giver tier. Native: user_milestones has
    // no entity. Here for the same reason as totalGivenPence.
    @Query(value = "SELECT milestone FROM user_milestones WHERE user_id = :userId", nativeQuery = true)
    List<String> milestoneNames(@Param("userId") Long userId);

    // When each milestone was first reached, for the tier history on Your giving (GiverTierThresholds.earnedDates)
    interface MilestoneReached {
        String getMilestone();

        Instant getReachedAt();
    }

    @Query(value = "SELECT milestone AS milestone, reached_at AS reachedAt FROM user_milestones WHERE user_id = :userId",
            nativeQuery = true)
    List<MilestoneReached> milestonesReached(@Param("userId") Long userId);

    // Records a milestone the first time it's reached; later calls change nothing. Call it inside the transaction
    // of the action itself, so a failed action records nothing. milestone: a Milestone name.
    @Modifying
    @Query(value = "INSERT INTO user_milestones (user_id, milestone) VALUES (:userId, :milestone) ON CONFLICT DO NOTHING",
            nativeQuery = true)
    void recordMilestone(@Param("userId") Long userId, @Param("milestone") String milestone);
}
