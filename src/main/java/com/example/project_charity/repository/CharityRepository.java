package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CharityRepository extends JpaRepository<Charity, Long> {
    Optional<Charity> findByName(String name);

    Optional<Charity> findByAuth0Id(String auth0Id);

    boolean existsByCharityNumber(Long charityNumber);

    Optional<Charity> findByCharityNumber(Long charityNumber);

    // The charities a user has a connection to: in one of their pies, donated to before, or the one asked for
    // (preselectedId may be null). Used for the schedule form, as listing every registered charity is too many.
    @Query("""
            SELECT c FROM Charity c
            WHERE c.id = :preselectedId
               OR c.id IN (SELECT t.charity.id FROM Transaction t WHERE t.user.id = :userId)
               OR c.id IN (SELECT s.charity.id FROM PieSlice s WHERE s.pie.user.id = :userId)
            ORDER BY c.name
            """)
    List<Charity> findScheduleTargets(@Param("userId") Long userId, @Param("preselectedId") Long preselectedId);
}
