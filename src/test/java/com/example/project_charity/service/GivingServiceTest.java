package com.example.project_charity.service;

import com.example.project_charity.market.MarketDataService;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.GivingPortfolio.CauseGiving;
import com.example.project_charity.service.GivingPortfolio.CharityGiving;
import com.example.project_charity.service.GivingPortfolio.Slice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GivingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final long OXFAM_NUMBER = 202918L;
    private static final long RSPCA_NUMBER = 219099L;

    private final TransactionService transactionService = mock(TransactionService.class);
    private final ScheduledDonationService scheduledDonationService = mock(ScheduledDonationService.class);
    private final MarketDataService marketDataService = mock(MarketDataService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final GivingService service = new GivingService(transactionService, scheduledDonationService,
            marketDataService, new GiverTierThresholds(), userRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    private final Charity oxfam = charity(1L, "Oxfam", OXFAM_NUMBER);
    private final Charity rspca = charity(2L, "RSPCA", RSPCA_NUMBER);
    private final Charity local = charity(3L, "Local Friends", null);   // not on the register

    @BeforeEach
    void setUp() {
        when(scheduledDonationService.summariesFor(7L)).thenReturn(List.of());
        when(marketDataService.causesOf(any())).thenReturn(Map.of());
    }

    private static Charity charity(long id, String name, Long number) {
        Charity c = new Charity(null, name, number, 0);
        c.setId(id);
        return c;
    }

    private static Transaction donation(Charity charity, int pence, String at) {
        Transaction t = new Transaction(null, charity, pence);
        t.setCreatedAt(Instant.parse(at));
        return t;
    }

    private static ScheduleSummary schedule(int pence, ScheduleFrequency frequency, LocalDate next, ScheduleStatus status) {
        return new ScheduleSummary(1L, ScheduleTargetType.CHARITY, "Oxfam", pence, frequency,
                frequency == ScheduleFrequency.MONTHLY ? null : 1, frequency == ScheduleFrequency.MONTHLY ? 1 : null,
                next, status, null, List.of());
    }

    private void given(Transaction... donations) {
        when(transactionService.donationsBy(7L)).thenReturn(List.of(donations));
    }

    @Test
    void totalsAndCharitiesLargestFirstWithTheirLatestDonation() {
        given(donation(oxfam, 500, "2026-12-01T10:00:00Z"),
                donation(rspca, 2000, "2026-11-01T10:00:00Z"),
                donation(oxfam, 700, "2026-12-08T10:00:00Z"));

        GivingPortfolio p = service.portfolioFor(7L);

        assertThat(p.totalGivenPence()).isEqualTo(3200);
        assertThat(p.donationCount()).isEqualTo(3);
        assertThat(p.charityCount()).isEqualTo(2);
        assertThat(p.hasGiven()).isTrue();
        assertThat(p.byCharity()).containsExactly(
                new CharityGiving(2L, "RSPCA", RSPCA_NUMBER, 2000, 1, Instant.parse("2026-11-01T10:00:00Z")),
                new CharityGiving(1L, "Oxfam", OXFAM_NUMBER, 1200, 2, Instant.parse("2026-12-08T10:00:00Z")));
    }

    // The tier comes from the total and the user's milestones: all the Getting started steps make Bronze,
    // and £60 is £190 short of Silver (£250), which also needs a schedule
    @Test
    void standingIsTheTierOfTheTotalGivenAndMilestones() {
        given(donation(oxfam, 4000, "2026-12-01T10:00:00Z"), donation(rspca, 2000, "2026-11-01T10:00:00Z"));
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("CHOSE_CAUSES", "SAVED_CHARITY", "MADE_PIE"));

        GiverTierThresholds.Standing standing = service.portfolioFor(7L).standing();

        assertThat(standing.tier()).isEqualTo(GiverTier.BRONZE);
        assertThat(standing.totalGivenPence()).isEqualTo(6000);
        assertThat(standing.progress()).isEqualTo("£190.00 and a scheduled donation to Silver");
    }

    // Tier history: donations and milestone dates together, in UK days
    @Test
    void tiersEarnedAtComeFromDonationsAndMilestones() {
        given(donation(oxfam, 4000, "2026-11-01T10:00:00Z"), donation(rspca, 2000, "2026-12-01T10:00:00Z"));
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("CHOSE_CAUSES", "SAVED_CHARITY", "MADE_PIE"));
        when(userRepository.milestonesReached(7L)).thenReturn(List.of(
                reached("CHOSE_CAUSES", "2026-10-01T10:00:00Z"),
                reached("SAVED_CHARITY", "2026-10-02T10:00:00Z"),
                reached("MADE_PIE", "2026-11-05T10:00:00Z"),
                reached("SOMETHING_OLD", "2026-01-01T10:00:00Z")));   // no longer a milestone: skipped

        GivingPortfolio p = service.portfolioFor(7L);

        assertThat(p.tiersEarnedAt()).containsOnlyKeys(GiverTier.BRONZE);
        assertThat(p.earnedOn(GiverTier.BRONZE)).isEqualTo("5 Nov 2026");
        assertThat(p.earnedOn(GiverTier.SILVER)).isNull();
    }

    private static UserRepository.MilestoneReached reached(String milestone, String at) {
        return new UserRepository.MilestoneReached() {
            public String getMilestone() { return milestone; }
            public Instant getReachedAt() { return Instant.parse(at); }
        };
    }

    // The share card's causes: the biggest three, not "Not classified"
    @Test
    void topCausesAreTheBiggestThreeClassified() {
        GivingPortfolio p = new GivingPortfolio(0, 0, 0, 0, List.of(), List.of(
                new GivingPortfolio.CauseGiving("Arts", 100), new GivingPortfolio.CauseGiving(GivingService.NOT_CLASSIFIED, 9_000),
                new GivingPortfolio.CauseGiving("Animals", 500), new GivingPortfolio.CauseGiving("Health", 200),
                new GivingPortfolio.CauseGiving("Poverty", 300)), List.of(), List.of(),
                DonationTimeline.of(List.of(), NOW), List.of(), new GiverTierThresholds().standingFor(0, java.util.Set.of()),
                java.util.Map.of());

        assertThat(p.topCauses()).containsExactly("Animals", "Poverty", "Health");
    }

    @Test
    void nothingGivenIsAnEmptyPortfolio() {
        given();

        GivingPortfolio p = service.portfolioFor(7L);

        assertThat(p.hasGiven()).isFalse();
        assertThat(p.totalGivenPence()).isZero();
        assertThat(p.byCharity()).isEmpty();
        assertThat(p.charitySlices()).isEmpty();
        assertThat(p.causeSlices()).isEmpty();
    }

    // Causes by short name. £10.01 to a charity with 3 causes: 333p each, and the 2p left over to its first cause, so it adds up exactly
    @Test
    void causesShareEachCharitysGivingEvenly() {
        given(donation(oxfam, 1001, "2026-12-01T10:00:00Z"), donation(rspca, 500, "2026-12-02T10:00:00Z"));
        when(marketDataService.causesOf(any())).thenReturn(Map.of(
                OXFAM_NUMBER, List.of(CharityCategory.POVERTY, CharityCategory.OVERSEAS_AID, CharityCategory.HUMAN_RIGHTS),
                RSPCA_NUMBER, List.of(CharityCategory.ANIMALS)));

        GivingPortfolio p = service.portfolioFor(7L);

        assertThat(p.byCause()).containsExactly(
                new CauseGiving("Animals", 500),
                new CauseGiving("Poverty", 335),
                new CauseGiving("Human Rights", 333),
                new CauseGiving("Overseas Aid", 333));
        assertThat(p.byCause().stream().mapToLong(CauseGiving::totalPence).sum()).isEqualTo(p.totalGivenPence());
    }

    @Test
    void charitiesWithoutCausesOrARegisteredNumberAreNotClassified() {
        given(donation(oxfam, 300, "2026-12-01T10:00:00Z"), donation(local, 200, "2026-12-02T10:00:00Z"));

        GivingPortfolio p = service.portfolioFor(7L);

        assertThat(p.byCause()).containsExactly(new CauseGiving(GivingService.NOT_CLASSIFIED, 500));
        assertThat(p.causeSlices()).containsExactly(new Slice(GivingService.NOT_CLASSIFIED, 500, 100, null, true));
    }

    @Test
    void charitySlicesLinkToTheCharityPageWhenItHasANumber() {
        given(donation(oxfam, 750, "2026-12-01T10:00:00Z"), donation(local, 250, "2026-12-02T10:00:00Z"));

        assertThat(service.portfolioFor(7L).charitySlices()).containsExactly(
                new Slice("Oxfam", 750, 75, "/charities/202918", false),
                new Slice("Local Friends", 250, 25, null, false));
    }

    // 52 weeks or 26 fortnights spread over 12 months; paused schedules don't count
    @Test
    void monthlyScheduledGivingAveragesActiveSchedules() {
        given();
        when(scheduledDonationService.summariesFor(7L)).thenReturn(List.of(
                schedule(500, ScheduleFrequency.WEEKLY, LocalDate.of(2026, 12, 14), ScheduleStatus.ACTIVE),
                schedule(1000, ScheduleFrequency.FORTNIGHTLY, LocalDate.of(2026, 12, 18), ScheduleStatus.ACTIVE),
                schedule(2000, ScheduleFrequency.MONTHLY, LocalDate.of(2027, 1, 1), ScheduleStatus.ACTIVE),
                schedule(9999, ScheduleFrequency.MONTHLY, LocalDate.of(2027, 1, 1), ScheduleStatus.PAUSED)));

        // 500 * 52 / 12 = 2166.67, 1000 * 26 / 12 = 2166.67, + 2000 = 6333.33
        assertThat(service.portfolioFor(7L).monthlyScheduledPence()).isEqualTo(6333);
    }

    @Test
    void upcomingIsTheSoonestFiveActivePayments() {
        given();
        List<ScheduleSummary> schedules = new ArrayList<>();
        for (int day = 20; day >= 14; day--) {
            schedules.add(schedule(100 + day, ScheduleFrequency.WEEKLY, LocalDate.of(2026, 12, day), ScheduleStatus.ACTIVE));
        }
        schedules.add(schedule(1, ScheduleFrequency.WEEKLY, LocalDate.of(2026, 12, 11), ScheduleStatus.PAUSED));
        when(scheduledDonationService.summariesFor(7L)).thenReturn(schedules);

        assertThat(service.portfolioFor(7L).upcoming()).extracting(ScheduleSummary::nextRunOn).containsExactly(
                LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16),
                LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 18));
    }

    @Test
    void timelineCountsTheUsersDonations() {
        given(donation(oxfam, 500, "2026-12-01T10:00:00Z"), donation(rspca, 250, "2026-11-15T10:00:00Z"));

        List<DonationTimeline.Point> months = service.portfolioFor(7L).timeline().monthly();

        assertThat(months.getLast().label()).isEqualTo("Dec 2026");
        assertThat(months.getLast().raisedPence()).isEqualTo(500);
        assertThat(months.getLast().cumulativePence()).isEqualTo(750);
    }

    // Whole percentages that add up to exactly 100 (largest remainder), so the donut is a full ring
    @Test
    void allocationPercentagesAddUpToExactly100() {
        List<Slice> slices = GivingService.allocation(List.of(
                new Slice("A", 1, 0, null, false), new Slice("B", 1, 0, null, false), new Slice("C", 1, 0, null, false)));

        assertThat(slices).extracting(Slice::percentage).containsExactly(34, 33, 33);
    }

    @Test
    void beyondEightSlicesTheSmallestGoIntoOther() {
        List<Slice> parts = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            parts.add(new Slice("Charity " + i, 1000 - i * 10, 0, null, false));
        }

        List<Slice> slices = GivingService.allocation(parts);

        assertThat(slices).hasSize(GivingService.MAX_SLICES);
        assertThat(slices.getLast().label()).isEqualTo(GivingService.OTHER);
        assertThat(slices.getLast().muted()).isTrue();
        assertThat(slices.getLast().pence()).isEqualTo(930 + 920 + 910);
        assertThat(slices).extracting(Slice::percentage).containsExactly(11, 10, 10, 10, 10, 10, 10, 29);
    }

    // The OTHER cause is also called "Other": it goes into the grey slice, so there's never two
    @Test
    void theOtherCauseGoesIntoTheGreyOtherSlice() {
        // The largest, so on its own it would be kept as a named slice
        List<Slice> parts = new ArrayList<>(List.of(new Slice(CharityCategory.OTHER.getShortName(), 2000, 0, null, false)));
        for (int i = 0; i < 8; i++) {
            parts.add(new Slice("Cause " + i, 1000 - i * 10, 0, null, false));
        }

        List<Slice> slices = GivingService.allocation(parts);

        assertThat(slices).hasSize(GivingService.MAX_SLICES);
        assertThat(slices).extracting(Slice::label).containsOnlyOnce(GivingService.OTHER);
        assertThat(slices.getLast()).extracting(Slice::label, Slice::pence, Slice::muted)
                .containsExactly(GivingService.OTHER, 2000L + 930, true);
    }

    // A part too small to show as 1% would be an invisible slice: it goes into "Other" instead
    @Test
    void partsTooSmallToSeeGoIntoOther() {
        List<Slice> slices = GivingService.allocation(List.of(
                new Slice("Big", 10_000, 0, null, false), new Slice("Tiny", 10, 0, null, false)));

        assertThat(slices).containsExactly(new Slice("Big", 10_000, 100, null, false));
    }

    @Test
    void allocationOfNothingIsEmpty() {
        assertThat(GivingService.allocation(List.of())).isEmpty();
    }

    @Test
    void giftAidIsAQuarterOfTheEligibleDonations() {
        Transaction giftAided = donation(oxfam, 2000, "2026-06-01T10:00:00Z");
        giftAided.setGiftAid(true);
        given(giftAided, donation(rspca, 5000, "2026-07-01T10:00:00Z"));

        assertThat(service.giftAidPenceFor(7L)).isEqualTo(500);
    }
}
