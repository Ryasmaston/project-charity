package com.example.project_charity.repository;

import com.example.project_charity.model.UserCategoryPreference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserCategoryPreferenceRepository extends JpaRepository<UserCategoryPreference, Long> {

    List<UserCategoryPreference> findByUserId(Long userId);

    // Bulk delete, flushed straight away so re-adding a code in the same transaction can't hit the unique constraint
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserCategoryPreference p WHERE p.userId = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
