package com.example.project_charity.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledDonationJobTest {

    // Each schedule pays in its own transaction: one failing mustn't stop the rest
    @Test
    void oneFailingScheduleDoesNotStopTheOthers() {
        ScheduledDonationService service = mock(ScheduledDonationService.class);
        when(service.dueScheduleIds()).thenReturn(List.of(1L, 2L, 3L));
        when(service.runIfDue(2L)).thenThrow(new IllegalStateException("database hiccup"));

        new ScheduledDonationJob(service).payDue();

        verify(service).runIfDue(1L);
        verify(service).runIfDue(2L);
        verify(service).runIfDue(3L);
    }
}
