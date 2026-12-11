package com.example.project_charity.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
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

// What happened on one due date of a schedule. The table allows one row per schedule and due date,
// which is what stops a due date being paid twice.
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "scheduled_donation_runs")
public class ScheduledDonationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_id", nullable = false)
    private ScheduledDonation schedule;

    @Column(nullable = false)
    private LocalDate dueOn;

    @Column(nullable = false)
    private Instant ranAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ScheduleRunOutcome outcome;

    // What was donated; null unless the outcome is PAID
    // In pence (GBP). The column is still called points_amount from before the site used money.
    @Column(name = "points_amount")
    private Integer amountPence;

    public ScheduledDonationRun(ScheduledDonation schedule, LocalDate dueOn, Instant ranAt,
                                ScheduleRunOutcome outcome, Integer amountPence) {
        this.schedule = schedule;
        this.dueOn = dueOn;
        this.ranAt = ranAt;
        this.outcome = outcome;
        this.amountPence = amountPence;
    }
}
