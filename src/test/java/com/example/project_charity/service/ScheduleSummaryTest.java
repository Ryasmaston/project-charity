package com.example.project_charity.service;

import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleRunOutcome;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScheduleSummaryTest {

    private static ScheduleSummary summary(ScheduleTargetType type, String name, ScheduleFrequency frequency,
                                           Integer dayOfWeek, Integer dayOfMonth) {
        return new ScheduleSummary(1L, type, name, 100, frequency, dayOfWeek, dayOfMonth,
                LocalDate.of(2026, 12, 14), ScheduleStatus.ACTIVE, null, List.of());
    }

    @Test
    void frequencyLabels() {
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.WEEKLY, 1, null).frequencyLabel())
                .isEqualTo("Every Monday");
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.FORTNIGHTLY, 5, null).frequencyLabel())
                .isEqualTo("Every other Friday");
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.MONTHLY, null, 1).frequencyLabel())
                .isEqualTo("Monthly on the 1st");
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.MONTHLY, null, 28).frequencyLabel())
                .isEqualTo("Monthly on the 28th");
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.MONTHLY, null, 31).frequencyLabel())
                .isEqualTo("Monthly on the 31st, or the last day of shorter months");
    }

    @Test
    void ordinals() {
        assertThat(List.of(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 28, 30, 31).stream().map(ScheduleSummary::ordinal))
                .containsExactly("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "28th", "30th", "31st");
    }

    @Test
    void targetLabelsIncludingGoneTargets() {
        assertThat(summary(ScheduleTargetType.PIE, "Monthly giving", ScheduleFrequency.MONTHLY, null, 1).targetLabel())
                .isEqualTo("your pie Monthly giving");
        assertThat(summary(ScheduleTargetType.CHARITY, "Oxfam", ScheduleFrequency.MONTHLY, null, 1).targetLabel())
                .isEqualTo("Oxfam");
        assertThat(summary(ScheduleTargetType.PIE, null, ScheduleFrequency.MONTHLY, null, 1).targetLabel())
                .isEqualTo("a deleted pie");
        assertThat(summary(ScheduleTargetType.CHARITY, null, ScheduleFrequency.MONTHLY, null, 1).targetLabel())
                .isEqualTo("a charity that has left");
    }

    // Early means paid (UK date) before its due date, i.e. with Pay now
    @Test
    void runIsEarlyWhenPaidBeforeItsDate() {
        LocalDate due = LocalDate.of(2026, 12, 14);
        assertThat(new ScheduleSummary.Run(due, Instant.parse("2026-12-10T12:00:00Z"), ScheduleRunOutcome.PAID, 100).early()).isTrue();
        assertThat(new ScheduleSummary.Run(due, Instant.parse("2026-12-14T00:05:00Z"), ScheduleRunOutcome.PAID, 100).early()).isFalse();
        // In summer the UK is an hour ahead: 23:30 UTC on 13 June is already 14 June there
        assertThat(new ScheduleSummary.Run(LocalDate.of(2026, 6, 14), Instant.parse("2026-06-13T23:30:00Z"),
                ScheduleRunOutcome.PAID, 100).early()).isFalse();
    }

    @Test
    void parsesTargetValues() {
        assertThat(ScheduleTargetOption.parse("pie:5")).contains(new ScheduleTargetOption.Target(ScheduleTargetType.PIE, 5L));
        assertThat(ScheduleTargetOption.parse("charity:3")).contains(new ScheduleTargetOption.Target(ScheduleTargetType.CHARITY, 3L));
        assertThat(ScheduleTargetOption.parse("pie:")).isEmpty();
        assertThat(ScheduleTargetOption.parse("user:1")).isEmpty();
        assertThat(ScheduleTargetOption.parse("pie:-1")).isEmpty();
        assertThat(ScheduleTargetOption.parse(null)).isEmpty();
        assertThat(ScheduleTargetOption.value(ScheduleTargetType.PIE, 5L)).isEqualTo("pie:5");
    }
}
