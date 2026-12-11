package com.example.project_charity.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Pays scheduled donations that are due: every hour, and once at startup so payments missed while the app
// was down go out straight away rather than at the next hour. Due dates are UK dates, so a schedule due on
// Monday pays soon after midnight UK time on Monday.
//
// Each schedule is paid in its own transaction (runIfDue), so one failing doesn't undo the others;
// a failed one is tried again at the next run.
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledDonationJob {

    private final ScheduledDonationService scheduledDonationService;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        payDue();
    }

    @Scheduled(cron = "${scheduled-donations.cron:0 5 * * * *}", zone = "Europe/London")
    public void hourly() {
        payDue();
    }

    void payDue() {
        for (Long id : scheduledDonationService.dueScheduleIds()) {
            try {
                scheduledDonationService.runIfDue(id);
            } catch (RuntimeException e) {
                log.error("Scheduled donation {} failed; it will be tried again at the next run", id, e);
            }
        }
    }
}
