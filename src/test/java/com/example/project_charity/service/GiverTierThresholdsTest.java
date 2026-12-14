package com.example.project_charity.service;

import com.example.project_charity.service.GiverTierThresholds.Standing;
import com.example.project_charity.service.GiverTierThresholds.StepStatus;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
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
    void namesLabelsAndRingClasses() {
        assertThat(GiverTier.GOLD.getLabel()).isEqualTo("Gold giver");
        assertThat(GiverTier.DIAMOND.getCssClass()).isEqualTo("tier-diamond");
        assertThat(GiverTier.NONE.getLabel()).isNull();
        assertThat(GiverTier.NONE.getCssClass()).isNull();
    }
}
