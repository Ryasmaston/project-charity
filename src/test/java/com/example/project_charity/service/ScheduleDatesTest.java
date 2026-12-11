package com.example.project_charity.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static com.example.project_charity.model.ScheduleFrequency.FORTNIGHTLY;
import static com.example.project_charity.model.ScheduleFrequency.MONTHLY;
import static com.example.project_charity.model.ScheduleFrequency.WEEKLY;
import static org.assertj.core.api.Assertions.assertThat;

class ScheduleDatesTest {

    // Wednesday
    private static final LocalDate WED_9_DEC = LocalDate.of(2026, 12, 9);
    private static final int MONDAY = 1;
    private static final int WEDNESDAY = 3;

    @Test
    void weeklyStartsOnTheNextMatchingWeekday() {
        assertThat(ScheduleDates.firstDue(WEEKLY, MONDAY, null, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(ScheduleDates.firstDue(FORTNIGHTLY, MONDAY, null, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    // Resuming never pays the same day
    @Test
    void resumingOnTheScheduledWeekdayStartsNextWeek() {
        assertThat(ScheduleDates.firstDue(WEEKLY, WEDNESDAY, null, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    void monthlyStartsThisMonthIfTheDayIsStillToCome() {
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 20, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 20));
    }

    @Test
    void monthlyStartsNextMonthIfTheDayIsTodayOrPast() {
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 9, WED_9_DEC)).isEqualTo(LocalDate.of(2027, 1, 9));
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 1, WED_9_DEC)).isEqualTo(LocalDate.of(2027, 1, 1));
    }

    @Test
    void nextAfterStepsOneInterval() {
        LocalDate mon = LocalDate.of(2026, 12, 14);
        assertThat(ScheduleDates.nextAfter(WEEKLY, null, mon, mon)).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(ScheduleDates.nextAfter(FORTNIGHTLY, null, mon, mon)).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(ScheduleDates.nextAfter(MONTHLY, 14, mon, mon)).isEqualTo(LocalDate.of(2027, 1, 14));
    }

    // The 28th exists in February, so monthly schedules never drift
    @Test
    void monthlyOnThe28thGoesThroughFebruary() {
        LocalDate jan28 = LocalDate.of(2027, 1, 28);
        assertThat(ScheduleDates.nextAfter(MONTHLY, 28, jan28, jan28)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(ScheduleDates.nextAfter(MONTHLY, 28, LocalDate.of(2027, 2, 28), LocalDate.of(2027, 2, 28)))
                .isEqualTo(LocalDate.of(2027, 3, 28));
    }

    // A day some months don't have pays on the last day of those months, then goes back to the chosen day
    @Test
    void the31stPaysOnTheLastDayOfShorterMonths() {
        LocalDate jan31 = LocalDate.of(2027, 1, 31);
        LocalDate feb = ScheduleDates.nextAfter(MONTHLY, 31, jan31, jan31);
        LocalDate mar = ScheduleDates.nextAfter(MONTHLY, 31, feb, feb);
        LocalDate apr = ScheduleDates.nextAfter(MONTHLY, 31, mar, mar);
        LocalDate may = ScheduleDates.nextAfter(MONTHLY, 31, apr, apr);

        assertThat(feb).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(mar).as("back to the 31st, not stuck on the 28th").isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(apr).isEqualTo(LocalDate.of(2027, 4, 30));
        assertThat(may).isEqualTo(LocalDate.of(2027, 5, 31));
    }

    @Test
    void the29thAndLeapYears() {
        LocalDate jan29 = LocalDate.of(2028, 1, 29);
        assertThat(ScheduleDates.nextAfter(MONTHLY, 29, jan29, jan29)).isEqualTo(LocalDate.of(2028, 2, 29));
        LocalDate jan29NotLeap = LocalDate.of(2027, 1, 29);
        assertThat(ScheduleDates.nextAfter(MONTHLY, 29, jan29NotLeap, jan29NotLeap)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    // Resuming a 31st schedule in a short month: that month's last day, if it's still to come
    @Test
    void resumingInAShortMonthUsesItsLastDay() {
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 31, LocalDate.of(2027, 2, 10))).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 31, LocalDate.of(2027, 2, 28))).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(ScheduleDates.firstDue(MONTHLY, null, 30, LocalDate.of(2027, 1, 31))).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    // After the app was down, the schedule moves straight to its next date after today: no backlog
    @Test
    void missedDatesAreSkippedOver() {
        LocalDate due = LocalDate.of(2026, 11, 16); // Monday, three weeks ago
        assertThat(ScheduleDates.nextAfter(WEEKLY, null, due, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(ScheduleDates.nextAfter(MONTHLY, 16, LocalDate.of(2026, 9, 16), WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    // Fortnightly keeps to its own fortnight (stepping from the last due date, not from today)
    @Test
    void fortnightlyKeepsItsFortnight() {
        LocalDate due = LocalDate.of(2026, 11, 23); // Monday
        // Missed on 23 Nov (and 7 Dec); today is Wed 9 Dec. The next Monday, 14 Dec, would be the wrong week.
        assertThat(ScheduleDates.nextAfter(FORTNIGHTLY, null, due, WED_9_DEC)).isEqualTo(LocalDate.of(2026, 12, 21));
    }
}
