package com.example.project_charity.repository;

import com.example.project_charity.model.SavedCharity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SavedCharityRepository extends JpaRepository<SavedCharity, Long> {

    // Newest first, with each charity loaded in the same query
    @Query("""
            SELECT s FROM SavedCharity s JOIN FETCH s.charity
            WHERE s.user.id = :userId
            ORDER BY s.createdAt DESC, s.id DESC
            """)
    List<SavedCharity> findByUserIdNewestFirst(@Param("userId") Long userId);

    boolean existsByUserIdAndCharityId(Long userId, Long charityId);

    // How many users have saved a charity (the charity dashboard)
    long countByCharityId(Long charityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM SavedCharity s WHERE s.user.id = :userId AND s.charity.id = :charityId")
    void deleteByUserIdAndCharityId(@Param("userId") Long userId, @Param("charityId") Long charityId);
}
