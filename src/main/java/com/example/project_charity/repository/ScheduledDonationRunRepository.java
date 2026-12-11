package com.example.project_charity.repository;

import com.example.project_charity.model.ScheduledDonationRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface ScheduledDonationRunRepository extends JpaRepository<ScheduledDonationRun, Long> {

    boolean existsByScheduleIdAndDueOn(Long scheduleId, LocalDate dueOn);

    // Newest first, for showing each schedule's recent payments
    List<ScheduledDonationRun> findByScheduleIdInOrderByRanAtDescIdDesc(Collection<Long> scheduleIds);
}
