package com.example.project_charity.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

// A recurring donation: an amount of money to a charity, or through one of the user's pies, on a timetable.
// next_run_on is a date in UK time; the hourly job pays schedules whose date has come.
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "scheduled_donations")
public class ScheduledDonation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    private ScheduleTargetType targetType;

    // Exactly one of these matches targetType. The database sets it to null if the charity leaves or the pie
    // is deleted, and the schedule pauses at its next payment.
    @ManyToOne
    @JoinColumn(name = "charity_id")
    private Charity charity;

    @ManyToOne
    @JoinColumn(name = "pie_id")
    private Pie pie;

    // In pence (GBP)
    @Column(nullable = false)
    private Integer amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ScheduleFrequency frequency;

    // ISO weekday, 1 = Monday (weekly and fortnightly only)
    private Integer dayOfWeek;

    // 1 to 28 (monthly only)
    private Integer dayOfMonth;

    @Column(nullable = false)
    private LocalDate nextRunOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ScheduleStatus status = ScheduleStatus.ACTIVE;

    // Why the schedule was paused, if it wasn't the user who paused it
    private String pausedReason;

    @Column(nullable = false)
    private Instant createdAt;
}
