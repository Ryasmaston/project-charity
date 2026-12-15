package com.example.project_charity.service;

import com.example.project_charity.service.GiverTierThresholds.Requirement;
import com.example.project_charity.service.GiverTierThresholds.Rung;
import com.example.project_charity.service.GiverTierThresholds.Standing;
import com.example.project_charity.service.GiverTierThresholds.StepStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.project_charity.service.Milestone.CHOSE_CAUSES;
import static com.example.project_charity.service.Milestone.MADE_PIE;
import static com.example.project_charity.service.Milestone.SAVED_CHARITY;
import static com.example.project_charity.service.Milestone.SET_UP_SCHEDULE;
import static org.assertj.core.api.Assertions.assertThat;

class GiverTierThresholdsTest {

    private final GiverTierThresholds thresholds = new GiverTierThresholds();

    // The three step milestones; the fourth step, a donation, is any amount given
    private static final Set<Milestone> STEPS = EnumSet.of(CHOSE_CAUSES, SAVED_CHARITY, MADE_PIE);

    private static Set<Milestone> with(Set<Milestone> base, Milestone... more) {
        Set<Milestone> all = EnumSet.noneOf(Milestone.class);
        all.addAll(base);
        all.addAll(Set.of(more));
        return all;
    }

    @Test
    void nothingDoneIsNoTierWithAllFourStepsToGo() {
        Standing s = thresholds.standingFor(0, Set.of());

        assertThat(s.tier()).isEqualTo(GiverTier.NONE);
        assertThat(s.nextTier()).isEqualTo(GiverTier.BRONZE);
        assertThat(s.steps()).extracting(StepStatus::step).containsExactly(GettingStartedStep.values());
        assertThat(s.steps()).noneMatch(StepStatus::done);
        assertThat(s.gettingStarted()).isTrue();
        assertThat(s.progress()).isEqualTo("0 of 4 steps to Bronze");
        assertThat(s.badgeTooltip()).isEqualTo("4 steps to Bronze");
    }

    // A donation of any size is the "Make a donation" step
    @Test
    void bronzeNeedsAllFourSteps() {
        assertThat(thresholds.tierFor(0, STEPS)).isEqualTo(GiverTier.NONE);
        assertThat(thresholds.tierFor(1, EnumSet.of(CHOSE_CAUSES, SAVED_CHARITY))).isEqualTo(GiverTier.NONE);
        assertThat(thresholds.tierFor(1, STEPS)).isEqualTo(GiverTier.BRONZE);

        Standing three = thresholds.standingFor(0, STEPS);
        assertThat(three.stepsDone()).isEqualTo(3);
        assertThat(three.progress()).isEqualTo("3 of 4 steps to Bronze");
        assertThat(three.badgeTooltip()).isEqualTo("1 step to Bronze");
    }

    // Bronze is steps only: money alone doesn't earn it
    @Test
    void moneyAloneIsNotBronze() {
        assertThat(thresholds.tierFor(20_000, Set.of())).isEqualTo(GiverTier.NONE);
    }

    @Test
    void silverNeedsTheMoneyAndASchedule() {
        assertThat(thresholds.tierFor(25_000, with(STEPS, SET_UP_SCHEDULE))).isEqualTo(GiverTier.SILVER);
        assertThat(thresholds.tierFor(24_999, with(STEPS, SET_UP_SCHEDULE))).isEqualTo(GiverTier.BRONZE);
        assertThat(thresholds.tierFor(30_000, STEPS)).isEqualTo(GiverTier.BRONZE);
    }

    // Your tier is the highest whose requirements you meet: the Bronze steps aren't needed for Silver
    @Test
    void silverDoesNotNeedTheBronzeSteps() {
        assertThat(thresholds.tierFor(30_000, EnumSet.of(SET_UP_SCHEDULE))).isEqualTo(GiverTier.SILVER);
    }

    @Test
    void withoutAScheduleOrTheStepsLotsGivenIsStillNoTier() {
        assertThat(thresholds.tierFor(30_000, EnumSet.of(SAVED_CHARITY))).isEqualTo(GiverTier.NONE);
    }

    @Test
    void theScheduleRequirementCarriesUpToGoldAndDiamond() {
        assertThat(thresholds.tierFor(100_000, with(STEPS, SET_UP_SCHEDULE))).isEqualTo(GiverTier.GOLD);
        assertThat(thresholds.tierFor(500_000, with(STEPS, SET_UP_SCHEDULE))).isEqualTo(GiverTier.DIAMOND);
        assertThat(thresholds.tierFor(500_000, STEPS)).isEqualTo(GiverTier.BRONZE);

        Standing noSchedule = thresholds.standingFor(150_000, STEPS);
        assertThat(noSchedule.nextTier()).isEqualTo(GiverTier.SILVER);
        assertThat(noSchedule.progress()).isEqualTo("Set up a scheduled donation to reach Silver");
    }

    @Test
    void progressToSilverSaysWhatIsMissing() {
        assertThat(thresholds.standingFor(21_000, with(STEPS, SET_UP_SCHEDULE)).progress()).isEqualTo("£40.00 to Silver");
        assertThat(thresholds.standingFor(21_000, STEPS).progress()).isEqualTo("£40.00 and a scheduled donation to Silver");
        assertThat(thresholds.standingFor(26_000, STEPS).progress()).isEqualTo("Set up a scheduled donation to reach Silver");

        Standing s = thresholds.standingFor(21_000, STEPS);
        assertThat(s.toNextPence()).isEqualTo(4_000);
        assertThat(s.needsSchedule()).isTrue();
        assertThat(s.gettingStarted()).isFalse();
    }

    @Test
    void progressBeyondSilver() {
        Standing gold = thresholds.standingFor(124_000, with(STEPS, SET_UP_SCHEDULE));

        assertThat(gold.tier()).isEqualTo(GiverTier.GOLD);
        assertThat(gold.progress()).isEqualTo("£3,760.00 to Diamond");
        assertThat(gold.badgeTooltip()).isEqualTo("Gold giver · £1,240.00 given");
    }

    @Test
    void diamondIsTheTopTier() {
        Standing top = thresholds.standingFor(600_000, EnumSet.of(SET_UP_SCHEDULE));

        assertThat(top.tier()).isEqualTo(GiverTier.DIAMOND);
        assertThat(top.topTier()).isTrue();
        assertThat(top.nextTier()).isNull();
        assertThat(top.toNextPence()).isZero();
        assertThat(top.needsSchedule()).isFalse();
        assertThat(top.progress()).isEqualTo("Top tier");
    }

    // ----- Tier history: when each tier was first earned -----

    private static Instant day(int month, int day) {
        return Instant.parse(String.format("2026-%02d-%02dT10:00:00Z", month, day));
    }

    private static GiverTierThresholds.Gift gift(Instant at, long pence) {
        return new GiverTierThresholds.Gift(at, pence);
    }

    // Bronze is earned when the last of its four steps is done: here the first donation, on 5 March
    @Test
    void bronzeIsEarnedWhenTheLastStepIsDone() {
        Map<GiverTier, Instant> earned = thresholds.earnedDates(
                List.of(gift(day(3, 5), 500), gift(day(3, 1), 0 + 100)),   // given out of order
                Map.of(CHOSE_CAUSES, day(1, 10), SAVED_CHARITY, day(2, 2), MADE_PIE, day(3, 3)));

        assertThat(earned).containsOnlyKeys(GiverTier.BRONZE);
        assertThat(earned.get(GiverTier.BRONZE)).isEqualTo(day(3, 3));   // the first donation was 1 March
    }

    @Test
    void nothingEarnedHasNoDates() {
        assertThat(thresholds.earnedDates(List.of(gift(day(1, 1), 50_000)), Map.of(CHOSE_CAUSES, day(1, 1)))).isEmpty();
    }

    // Silver: when the running total passes £250 and a schedule exists, whichever comes later
    @Test
    void silverIsEarnedWhenTheMoneyAndTheScheduleAreBothThere() {
        Map<Milestone, Instant> steps = Map.of(CHOSE_CAUSES, day(1, 1), SAVED_CHARITY, day(1, 1), MADE_PIE, day(1, 1));

        // £150 then £100: £250 on 1 May; the schedule came first
        Map<Milestone, Instant> withSchedule = new java.util.HashMap<>(steps);
        withSchedule.put(SET_UP_SCHEDULE, day(2, 1));
        Map<GiverTier, Instant> money = thresholds.earnedDates(
                List.of(gift(day(4, 1), 15_000), gift(day(5, 1), 10_000)), withSchedule);
        assertThat(money.get(GiverTier.SILVER)).isEqualTo(day(5, 1));
        assertThat(money).doesNotContainKey(GiverTier.GOLD);

        // The money came first; the schedule on 6 June
        withSchedule.put(SET_UP_SCHEDULE, day(6, 6));
        Map<GiverTier, Instant> schedule = thresholds.earnedDates(List.of(gift(day(4, 1), 30_000)), withSchedule);
        assertThat(schedule.get(GiverTier.SILVER)).isEqualTo(day(6, 6));
        assertThat(schedule.get(GiverTier.BRONZE)).isEqualTo(day(4, 1));
    }

    // Each tier on its own date as the total grows
    @Test
    void eachTierHasItsOwnDate() {
        Map<GiverTier, Instant> earned = thresholds.earnedDates(
                List.of(gift(day(1, 2), 30_000), gift(day(2, 2), 80_000), gift(day(3, 2), 400_000)),
                Map.of(CHOSE_CAUSES, day(1, 1), SAVED_CHARITY, day(1, 1), MADE_PIE, day(1, 1), SET_UP_SCHEDULE, day(1, 1)));

        assertThat(earned).containsExactly(
                Map.entry(GiverTier.BRONZE, day(1, 2)),
                Map.entry(GiverTier.SILVER, day(1, 2)),
                Map.entry(GiverTier.GOLD, day(2, 2)),     // £300 + £800 = £1,100
                Map.entry(GiverTier.DIAMOND, day(3, 2))); // + £4,000 = £5,100
    }

    // Silver without Bronze's steps earns Bronze on the same day, as the ladder shows
    @Test
    void reachingAHigherTierEarnsTheLowerOnesThen() {
        Map<GiverTier, Instant> earned = thresholds.earnedDates(
                List.of(gift(day(4, 4), 30_000)), Map.of(SET_UP_SCHEDULE, day(4, 1)));

        assertThat(earned.get(GiverTier.SILVER)).isEqualTo(day(4, 4));
        assertThat(earned.get(GiverTier.BRONZE)).isEqualTo(day(4, 4));

        // Bronze's steps done later don't move its date: tiers are earned once
        Map<GiverTier, Instant> later = thresholds.earnedDates(List.of(gift(day(4, 4), 30_000)),
                Map.of(SET_UP_SCHEDULE, day(4, 1), CHOSE_CAUSES, day(9, 9), SAVED_CHARITY, day(9, 9), MADE_PIE, day(9, 9)));
        assertThat(later.get(GiverTier.BRONZE)).isEqualTo(day(4, 4));
    }

    // giving.tiers.* properties change the amounts (in pounds)
    @Test
    void thresholdsCanBeChanged() {
        thresholds.setGold(500);

        assertThat(thresholds.tierFor(50_000, EnumSet.of(SET_UP_SCHEDULE))).isEqualTo(GiverTier.GOLD);
        assertThat(thresholds.standingFor(30_000, EnumSet.of(SET_UP_SCHEDULE)).toNextPence()).isEqualTo(20_000);
    }

    @Test
    void unknownStoredMilestonesAreSkipped() {
        assertThat(Milestone.fromNames(java.util.List.of("MADE_PIE", "SOMETHING_OLD")))
                .containsExactly(MADE_PIE);
    }

    @Test
    void namesLabelsTaglinesAndRingClasses() {
        assertThat(GiverTier.GOLD.getLabel()).isEqualTo("Gold giver");
        assertThat(GiverTier.SILVER.getTagline()).isEqualTo("Your daily slice: giving is part of your everyday.");
        assertThat(GiverTier.DIAMOND.getCssClass()).isEqualTo("tier-diamond");
        assertThat(GiverTier.NONE.getLabel()).isNull();
        assertThat(GiverTier.NONE.getTagline()).isNull();
        assertThat(GiverTier.NONE.getCssClass()).isNull();
        assertThat(GiverTier.values()).filteredOn(t -> t != GiverTier.NONE).allSatisfy(t -> assertThat(t.getTagline()).isNotBlank());
    }

    // The ladder: Bronze to Diamond, in order. Bronze is the steps; the rest are money and a schedule
    @Test
    void ladderListsEveryTierWithWhatItNeeds() {
        Standing s = thresholds.standingFor(0, Set.of(CHOSE_CAUSES));

        assertThat(s.ladder()).extracting(Rung::tier)
                .containsExactly(GiverTier.BRONZE, GiverTier.SILVER, GiverTier.GOLD, GiverTier.DIAMOND);
        Rung bronze = s.ladder().get(0);
        assertThat(bronze.next()).isTrue();
        assertThat(bronze.earned()).isFalse();
        assertThat(bronze.requirements()).extracting(Requirement::label)
                .containsExactly("Choose your causes", "Save a charity", "Make a donation", "Make a pie");
        assertThat(bronze.requirements()).extracting(Requirement::done).containsExactly(true, false, false, false);
        assertThat(bronze.requirements()).extracting(Requirement::href)
                .containsExactly("/profile#causes", "/discover", "/discover", "/#pies-section");
        assertThat(bronze.requirements()).noneMatch(Requirement::money);

        Rung gold = s.ladder().get(2);
        assertThat(gold.earned()).isFalse();
        assertThat(gold.next()).isFalse();
        assertThat(gold.requirements()).extracting(Requirement::label).containsExactly("£1,000 given", "A scheduled donation");
        Requirement schedule = gold.requirements().get(1);
        assertThat(schedule.done()).isFalse();
        assertThat(schedule.href()).isEqualTo("/profile#schedules");
        assertThat(schedule.money()).isFalse();
    }

    // A Gold giver: Bronze to Gold earned, Diamond next, its money part way
    @Test
    void ladderMarksEarnedAndNextTiers() {
        Standing s = thresholds.standingFor(124_000, with(STEPS, SET_UP_SCHEDULE));

        assertThat(s.ladder()).extracting(Rung::earned).containsExactly(true, true, true, false);
        assertThat(s.ladder()).extracting(Rung::next).containsExactly(false, false, false, true);

        Requirement money = s.ladder().get(3).requirements().get(0);
        assertThat(money.money()).isTrue();
        assertThat(money.done()).isFalse();
        assertThat(money.givenPence()).isEqualTo(124_000);
        assertThat(money.targetPence()).isEqualTo(500_000);
        assertThat(money.percent()).isEqualTo(24);
        assertThat(money.progressText()).isEqualTo("£1,240.00 of £5,000");
        assertThat(s.ladder().get(3).requirements().get(1).done()).isTrue();

        // Silver's money is done, and capped at its target
        Requirement silverMoney = s.ladder().get(1).requirements().get(0);
        assertThat(silverMoney.done()).isTrue();
        assertThat(silverMoney.givenPence()).isEqualTo(25_000);
        assertThat(silverMoney.percent()).isEqualTo(100);
    }

    // Silver without the Bronze steps: Bronze still shows as earned, with its steps as they are
    @Test
    void bronzeIsEarnedThroughAHigherTier() {
        Standing s = thresholds.standingFor(30_000, EnumSet.of(SET_UP_SCHEDULE));

        assertThat(s.tier()).isEqualTo(GiverTier.SILVER);
        Rung bronze = s.ladder().get(0);
        assertThat(bronze.earned()).isTrue();
        assertThat(bronze.next()).isFalse();
        assertThat(bronze.requirements()).extracting(Requirement::done).containsExactly(false, false, true, false);
        assertThat(s.ladder().get(2).next()).isTrue();
    }

    @Test
    void diamondHasNoNextRung() {
        Standing s = thresholds.standingFor(500_000, with(STEPS, SET_UP_SCHEDULE));

        assertThat(s.ladder()).allMatch(Rung::earned).noneMatch(Rung::next);
    }

    // The ladder follows giving.tiers.* too
    @Test
    void ladderUsesTheConfiguredAmounts() {
        thresholds.setGold(500);

        assertThat(thresholds.standingFor(0, Set.of()).ladder().get(2).requirements().get(0).label())
                .isEqualTo("£500 given");
    }
}
