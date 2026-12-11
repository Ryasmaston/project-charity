package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.service.DonationTimeline.Point;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DonationTimelineTest {

    private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");
    private final Charity charity = new Charity("auth0|c", "Charity", 0);

    private Transaction donation(String at, int pence) {
        Transaction t = new Transaction(null, charity, pence);
        t.setCreatedAt(Instant.parse(at));
        return t;
    }

    @Test
    void emptyHistoryGivesThirtyDaysAndTwelveMonthsOfZeros() {
        DonationTimeline timeline = DonationTimeline.of(List.of(), NOW);

        assertThat(timeline.daily()).hasSize(30);
        assertThat(timeline.monthly()).hasSize(12);
        assertThat(timeline.daily().getFirst().label()).isEqualTo("12 Nov");
        assertThat(timeline.daily().getLast().label()).isEqualTo("11 Dec");
        assertThat(timeline.monthly().getFirst().label()).isEqualTo("Jan 2026");
        assertThat(timeline.monthly().getLast().label()).isEqualTo("Dec 2026");
        assertThat(timeline.daily()).allMatch(p -> p.raisedPence() == 0 && p.cumulativePence() == 0);
    }

    @Test
    void bucketsByUkDateAndRunsATotalFromEarlierDonations() {
        DonationTimeline timeline = DonationTimeline.of(List.of(
                donation("2026-12-11T09:00:00Z", 500),
                donation("2026-12-10T23:30:00Z", 250),  // 23:30 on the 10th in London (GMT in winter)
                donation("2026-12-01T10:00:00Z", 1000),
                donation("2026-06-15T23:30:00Z", 300),  // 00:30 on 16 June in London (BST)
                donation("2025-11-01T10:00:00Z", 2000)  // before both windows
        ), NOW);

        Point today = timeline.daily().getLast();
        assertThat(today.raisedPence()).isEqualTo(500);
        assertThat(today.donations()).isEqualTo(1);
        assertThat(today.cumulativePence()).isEqualTo(4050);
        assertThat(timeline.daily().get(28).raisedPence()).isEqualTo(250);
        // The line starts at what was raised before the 30 days
        assertThat(timeline.daily().getFirst().cumulativePence()).isEqualTo(2300);

        Point december = timeline.monthly().getLast();
        assertThat(december.raisedPence()).isEqualTo(1750);
        assertThat(december.donations()).isEqualTo(3);
        assertThat(december.cumulativePence()).isEqualTo(4050);
        assertThat(timeline.monthly().get(5).label()).isEqualTo("Jun 2026");
        assertThat(timeline.monthly().get(5).raisedPence()).isEqualTo(300);
        assertThat(timeline.monthly().getFirst().cumulativePence()).isEqualTo(2000);
    }
}
