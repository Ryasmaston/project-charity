package com.example.project_charity.repository;

import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduledDonation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduledDonationRepository extends JpaRepository<ScheduledDonation, Long> {

    // A user's schedules, oldest first
    List<ScheduledDonation> findByUserIdOrderByCreatedAtAscIdAsc(Long userId);

    long countByUserIdAndStatus(Long userId, ScheduleStatus status);

    // Active schedules whose date has come (today or missed), most overdue first
    @Query("""
            select s.id from ScheduledDonation s
            where s.status = :status and s.nextRunOn <= :today
            order by s.nextRunOn, s.id""")
    List<Long> findDueIds(@Param("today") LocalDate today, @Param("status") ScheduleStatus status);

    // Locks the row until the transaction ends, so the hourly job and "Pay now" can't both pay the same date
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ScheduledDonation s where s.id = :id")
    Optional<ScheduledDonation> findByIdForUpdate(@Param("id") Long id);
}
