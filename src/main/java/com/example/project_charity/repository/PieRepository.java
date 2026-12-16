package com.example.project_charity.repository;

import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieVisibility;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

// JpaRepository (not CrudRepository) so PieService can flush() when replacing a pie's slices
public interface PieRepository extends JpaRepository<Pie, Long> {
    List<Pie> findByUserIdOrderByCreatedAtAsc(Long userId);

    // Only finds the pie if it belongs to this user, so someone else's pie looks like it doesn't exist
    Optional<Pie> findByIdAndUserId(Long id, Long userId);

    Optional<Pie> findByIdAndVisibility(Long id, PieVisibility visibility);

    Optional<Pie> findByUserIdAndName(Long userId, String name);

    boolean existsByUserIdAndName(Long userId, String name);

    boolean existsByUserIdAndNameAndIdNot(Long userId, String name, Long id);

    // Public pies users have shared that can still be donated through (a charity leaving removes its slice, so a
    // pie can drop below 100%). Most copied first; ties go to the most recently shared. Curated pies have their own list.
    @Query("""
            SELECT p FROM Pie p
            WHERE p.visibility = com.example.project_charity.model.PieVisibility.PUBLIC
              AND p.user IS NOT NULL
              AND (SELECT SUM(s.percentage) FROM PieSlice s WHERE s.pie = p) = 100
            ORDER BY (SELECT COUNT(c) FROM Pie c WHERE c.copiedFromPieId = p.id) DESC, p.sharedAt DESC, p.id DESC
            """)
    List<Pie> findPublicMostCopied(Limit limit);

    // The same pies, most recently shared first
    @Query("""
            SELECT p FROM Pie p
            WHERE p.visibility = com.example.project_charity.model.PieVisibility.PUBLIC
              AND p.user IS NOT NULL
              AND (SELECT SUM(s.percentage) FROM PieSlice s WHERE s.pie = p) = 100
            ORDER BY p.sharedAt DESC, p.id DESC
            """)
    List<Pie> findPublicNewest(Limit limit);

    // Curated pies (R__curated_pies.sql) that add up to 100%, in the order they were added
    @Query("""
            SELECT p FROM Pie p
            WHERE p.curatedKey IS NOT NULL
              AND p.visibility = com.example.project_charity.model.PieVisibility.PUBLIC
              AND (SELECT SUM(s.percentage) FROM PieSlice s WHERE s.pie = p) = 100
            ORDER BY p.id
            """)
    List<Pie> findCurated();

    // How many pies were copied from each of these pies. Pies with no copies are left out.
    @Query("""
            SELECT new com.example.project_charity.repository.PieCopyCount(p.copiedFromPieId, COUNT(p))
            FROM Pie p
            WHERE p.copiedFromPieId IN :pieIds
            GROUP BY p.copiedFromPieId
            """)
    List<PieCopyCount> countCopies(@Param("pieIds") Collection<Long> pieIds);
}
