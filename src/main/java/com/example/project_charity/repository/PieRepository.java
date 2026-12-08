package com.example.project_charity.repository;

import com.example.project_charity.model.Pie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// JpaRepository (not CrudRepository) so PieService can flush() when replacing a pie's slices
public interface PieRepository extends JpaRepository<Pie, Long> {
    List<Pie> findByUserIdOrderByCreatedAtAsc(Long userId);

    // Only finds the pie if it belongs to this user, so someone else's pie looks like it doesn't exist
    Optional<Pie> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndName(Long userId, String name);

    boolean existsByUserIdAndNameAndIdNot(Long userId, String name, Long id);
}
