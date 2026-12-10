package com.example.project_charity.service;

import com.example.project_charity.model.ScheduleFrequency;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;

// The date rules for scheduled donations. All dates are UK dates.
//
// Monthly schedules can be on any day from 1 to 31. In a month without that day, the payment is on the
// month's last day instead: the 31st pays on 28 (or 29) February, 30 April, then 31 May again.
// Every monthly date is worked out from the chosen day, never from the last payment, so it never drifts.
public final class ScheduleDates {

    private ScheduleDates() {
    }

    // The first payment of a resumed schedule: the next matching day after today.
    // (A new schedule's first date is the one the user picks.)
    public static LocalDate firstDue(ScheduleFrequency frequency, Integer dayOfWeek, Integer dayOfMonth, LocalDate today) {
        if (frequency == ScheduleFrequency.MONTHLY) {
            LocalDate thisMonth = inMonth(YearMonth.from(today), dayOfMonth);
            return thisMonth.isAfter(today) ? thisMonth : inMonth(YearMonth.from(today).plusMonths(1), dayOfMonth);
        }
        return today.with(TemporalAdjusters.next(DayOfWeek.of(dayOfWeek)));
    }

    // The due date after `due` that is later than `after`. Stepping from the last due date keeps a fortnightly
    // schedule on its own fortnight. A schedule that missed several dates (the app was down) moves straight
    // past them, so it never pays a backlog.
    public static LocalDate nextAfter(ScheduleFrequency frequency, Integer dayOfMonth, LocalDate due, LocalDate after) {
        LocalDate next = step(frequency, dayOfMonth, due);
        while (!next.isAfter(after)) {
            next = step(frequency, dayOfMonth, next);
        }
        return next;
    }

    // The chosen day in that month, or the month's last day if it's shorter
    public static LocalDate inMonth(YearMonth month, int dayOfMonth) {
        return month.atDay(Math.min(dayOfMonth, month.lengthOfMonth()));
    }

    private static LocalDate step(ScheduleFrequency frequency, Integer dayOfMonth, LocalDate date) {
        return switch (frequency) {
            case WEEKLY -> date.plusWeeks(1);
            case FORTNIGHTLY -> date.plusWeeks(2);
            case MONTHLY -> inMonth(YearMonth.from(date).plusMonths(1), dayOfMonth);
        };
    }
}
