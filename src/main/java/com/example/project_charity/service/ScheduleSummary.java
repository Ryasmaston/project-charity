package com.example.project_charity.service;

import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleRunOutcome;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.ScheduledDonation;
import com.example.project_charity.model.ScheduledDonationRun;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

// One schedule as the profile page shows it. targetName is null once the charity or pie has gone.
public record ScheduleSummary(Long id, ScheduleTargetType targetType, String targetName, int amountPence,
                              ScheduleFrequency frequency, Integer dayOfWeek, Integer dayOfMonth,
                              LocalDate nextRunOn, ScheduleStatus status, String pausedReason, List<Run> recentRuns) {

    static ScheduleSummary of(ScheduledDonation s, List<ScheduledDonationRun> runs) {
        String name = s.getTargetType() == ScheduleTargetType.PIE
                ? (s.getPie() == null ? null : s.getPie().getName())
                : (s.getCharity() == null ? null : s.getCharity().getName());
        return new ScheduleSummary(s.getId(), s.getTargetType(), name, s.getAmount(), s.getFrequency(),
                s.getDayOfWeek(), s.getDayOfMonth(), s.getNextRunOn(), s.getStatus(), s.getPausedReason(),
                runs.stream().map(r -> new Run(r.getDueOn(), r.getRanAt(), r.getOutcome(), r.getAmountPence())).toList());
    }

    public boolean active() {
        return status == ScheduleStatus.ACTIVE;
    }

    // e.g. "the pie Monthly giving", "Oxfam", or "a deleted pie"
    public String targetLabel() {
        if (targetName == null) {
            return targetType == ScheduleTargetType.PIE ? "a deleted pie" : "a charity that has left";
        }
        return targetType == ScheduleTargetType.PIE ? "your pie " + targetName : targetName;
    }

    // e.g. "Every Monday", "Every other Friday", "Monthly on the 1st",
    // "Monthly on the 31st, or the last day of shorter months"
    public String frequencyLabel() {
        return switch (frequency) {
            case WEEKLY -> "Every " + weekday(dayOfWeek);
            case FORTNIGHTLY -> "Every other " + weekday(dayOfWeek);
            case MONTHLY -> "Monthly on the " + ordinal(dayOfMonth)
                    + (dayOfMonth > 28 ? ", or the last day of shorter months" : "");
        };
    }

    static String weekday(int isoDay) {
        return DayOfWeek.of(isoDay).getDisplayName(TextStyle.FULL, Locale.UK);
    }

    static String ordinal(int day) {
        if (day >= 11 && day <= 13) {
            return day + "th";
        }
        return day + switch (day % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
    }

    // One due date: paid, skipped or the reason it paused
    public record Run(LocalDate dueOn, Instant ranAt, ScheduleRunOutcome outcome, Integer amountPence) {

        public String label() {
            return switch (outcome) {
                case PAID -> "Paid";
                case SKIPPED_NOT_ENOUGH_POINTS -> "Skipped: not enough funds";
                case PAUSED_TARGET_GONE, PAUSED_PIE_INCOMPLETE -> "Not paid: schedule paused";
            };
        }

        // Paid with "Pay now" before its date (compared in UK time)
        public boolean early() {
            return LocalDate.ofInstant(ranAt, ScheduledDonationService.UK).isBefore(dueOn);
        }
    }
}
