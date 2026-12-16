package com.example.project_charity.service;

import com.example.project_charity.model.CharityInitials;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A user's giving at a glance, for the "Your giving" page (GivingService): totals, where it went (by charity and by
 * cause), how it built up over time, and what scheduled donations will pay next. Amounts in pence.
 *
 * @param monthlyScheduledPence what the user's active schedules give in an average month
 * @param charitySlices         byCharity as donut slices (whole percentages adding up to 100)
 * @param causeSlices           byCause as donut slices
 * @param upcoming              the next payments of active schedules, soonest first
 * @param standing              the user's giver tier from their lifetime total, and how far it is to the next
 * @param tiersEarnedAt         when each tier the user has was first earned (GiverTierThresholds.earnedDates)
 */
public record GivingPortfolio(long totalGivenPence, int donationCount, int charityCount, long monthlyScheduledPence,
                              List<CharityGiving> byCharity, List<CauseGiving> byCause,
                              List<Slice> charitySlices, List<Slice> causeSlices,
                              DonationTimeline timeline, List<ScheduleSummary> upcoming,
                              GiverTierThresholds.Standing standing, Map<GiverTier, Instant> tiersEarnedAt) {

    private static final DateTimeFormatter EARNED_ON = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);
    /** How many causes the share card names */
    static final int SHARE_CAUSES = 3;

    /** One charity the user has given to. charityNumber is null for a charity not on the register. */
    public record CharityGiving(Long charityId, String name, Long charityNumber, long totalPence, int donations,
                                Instant lastDonatedAt) {
        /** For its avatar (fragments/charity-avatar.html) */
        public String initials() {
            return CharityInitials.of(name);
        }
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

    /** The day this tier was first earned, e.g. "3 Dec 2026"; null if it hasn't been */
    public String earnedOn(GiverTier tier) {
        Instant at = tiersEarnedAt.get(tier);
        return at == null ? null : EARNED_ON.format(at.atZone(DonationTimeline.ZONE));
    }

    /** The causes the user gives most to, for the share card: up to three, without "Not classified" */
    public List<String> topCauses() {
        return byCause.stream()
                .filter(c -> !GivingService.NOT_CLASSIFIED.equals(c.label()))
                .sorted(Comparator.comparingLong(CauseGiving::totalPence).reversed())
                .limit(SHARE_CAUSES)
                .map(CauseGiving::label)
                .toList();
    }
}
