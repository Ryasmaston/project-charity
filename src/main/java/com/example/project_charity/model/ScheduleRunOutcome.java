package com.example.project_charity.model;

// What happened on one due date of a scheduled donation
public enum ScheduleRunOutcome {
    PAID,
    SKIPPED_NOT_ENOUGH_POINTS,
    PAUSED_TARGET_GONE,     // the charity left, or the pie was deleted
    PAUSED_PIE_INCOMPLETE   // the pie no longer adds up to 100%, because a charity in it left
}
