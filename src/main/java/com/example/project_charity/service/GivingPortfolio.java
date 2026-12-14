package com.example.project_charity.service;

import java.time.Instant;
import java.util.List;

/**
 * A user's giving at a glance, for the "Your giving" page (GivingService): totals, where it went (by charity and by
 * cause), how it built up over time, and what scheduled donations will pay next. Amounts in pence.
 *
 * @param monthlyScheduledPence what the user's active schedules give in an average month
 * @param charitySlices         byCharity as donut slices (whole percentages adding up to 100)
 * @param causeSlices           byCause as donut slices
 * @param upcoming              the next payments of active schedules, soonest first
 * @param standing              the user's giver tier from their lifetime total, and how far it is to the next
 */
public record GivingPortfolio(long totalGivenPence, int donationCount, int charityCount, long monthlyScheduledPence,
                              List<CharityGiving> byCharity, List<CauseGiving> byCause,
                              List<Slice> charitySlices, List<Slice> causeSlices,
                              DonationTimeline timeline, List<ScheduleSummary> upcoming,
                              GiverTierThresholds.Standing standing) {

    /** One charity the user has given to. charityNumber is null for a charity not on the register. */
    public record CharityGiving(Long charityId, String name, Long charityNumber, long totalPence, int donations,
                                Instant lastDonatedAt) {
    }

    /** What went to one cause, with each charity's giving shared evenly between its causes. */
    public record CauseGiving(String label, long totalPence) {
    }

    /**
     * One slice of an allocation donut. href links the legend row (null for none). muted slices ("Other",
     * "Not classified") are drawn grey, so the colours stay for real charities and causes.
     */
    public record Slice(String label, long pence, int percentage, String href, boolean muted) {
    }

    public boolean hasGiven() {
        return donationCount > 0;
    }
}
