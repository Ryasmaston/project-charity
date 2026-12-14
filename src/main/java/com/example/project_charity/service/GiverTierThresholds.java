package com.example.project_charity.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The giver tier rules (docs/specs/giver-tiers.md):
 * <ul>
 *   <li>Bronze: all four Getting started steps, with no money requirement.</li>
 *   <li>Silver, Gold, Diamond: this much given in total (lifetime, in whole pounds), and a scheduled donation set up.</li>
 * </ul>
 * A user's tier is the highest one whose requirements they meet, so the steps aren't needed for Silver and up.
 * Everything counts once done, ever, so tiers never go down.
 * Override the amounts with giving.tiers.* properties, e.g. giving.tiers.gold=500, to suit the data.
 */
@Getter
@Setter
@Component
@ConfigurationProperties("giving.tiers")
public class GiverTierThresholds {

    private long silver = 250;
    private long gold = 1_000;
    private long diamond = 5_000;

    /** One Getting started step and whether it's done */
    public record StepStatus(GettingStartedStep step, boolean done) {
    }

    /**
     * Where a user stands: their tier, and what's missing for the next one.
     *
     * @param nextTier      null at the top tier
     * @param toNextPence   how much more to give for the next tier; 0 when the money's there, or the next is Bronze
     * @param needsSchedule the next tier needs a scheduled donation, and the user hasn't set one up
     * @param steps         all four Getting started steps, in order, each done or not
     */
    public record Standing(GiverTier tier, long totalGivenPence, GiverTier nextTier, long toNextPence,
                           boolean needsSchedule, List<StepStatus> steps) {

        public boolean topTier() {
            return nextTier == null;
        }

        public int stepsDone() {
            return (int) steps.stream().filter(StepStatus::done).count();
        }

        public int stepsLeft() {
            return steps.size() - stepsDone();
        }

        /** Below Bronze: the Getting started card and step counts apply */
        public boolean gettingStarted() {
            return tier == GiverTier.NONE;
        }

        /** What's left for the next tier, e.g. "2 of 4 steps to Bronze" or "£40.00 and a scheduled donation to Silver" */
        public String progress() {
            if (topTier()) {
                return "Top tier";
            }
            if (nextTier == GiverTier.BRONZE) {
                return stepsDone() + " of " + steps.size() + " steps to Bronze";
            }
            String money = Money.format(toNextPence);
            if (toNextPence > 0 && needsSchedule) {
                return money + " and a scheduled donation to " + nextTier.getName();
            }
            if (needsSchedule) {
                return "Set up a scheduled donation to reach " + nextTier.getName();
            }
            return money + " to " + nextTier.getName();
        }

        /** The header badge's tooltip: the tier and total, or how many steps are left to Bronze */
        public String badgeTooltip() {
            if (tier.getLabel() != null) {
                return tier.getLabel() + " · " + Money.format(totalGivenPence) + " given";
            }
            return stepsLeft() + (stepsLeft() == 1 ? " step" : " steps") + " to Bronze";
        }
    }

    public GiverTier tierFor(long totalGivenPence, Set<Milestone> milestones) {
        return standingFor(totalGivenPence, milestones).tier();
    }

    public Standing standingFor(long totalGivenPence, Set<Milestone> milestones) {
        List<StepStatus> steps = Arrays.stream(GettingStartedStep.values())
                .map(step -> new StepStatus(step, step.getMilestone() == null
                        ? totalGivenPence > 0
                        : milestones.contains(step.getMilestone())))
                .toList();
        boolean hasSchedule = milestones.contains(Milestone.SET_UP_SCHEDULE);

        GiverTier tier = GiverTier.NONE;
        if (steps.stream().allMatch(StepStatus::done)) {
            tier = GiverTier.BRONZE;
        }
        if (hasSchedule) {
            if (totalGivenPence >= diamond * 100) tier = GiverTier.DIAMOND;
            else if (totalGivenPence >= gold * 100) tier = GiverTier.GOLD;
            else if (totalGivenPence >= silver * 100) tier = GiverTier.SILVER;
        }

        GiverTier next = switch (tier) {
            case NONE -> GiverTier.BRONZE;
            case BRONZE -> GiverTier.SILVER;
            case SILVER -> GiverTier.GOLD;
            case GOLD -> GiverTier.DIAMOND;
            case DIAMOND -> null;
        };
        long toNext = 0;
        boolean needsSchedule = false;
        if (next != null && next != GiverTier.BRONZE) {
            toNext = Math.max(0, poundsFor(next) * 100 - totalGivenPence);
            needsSchedule = !hasSchedule;
        }
        return new Standing(tier, totalGivenPence, next, toNext, needsSchedule, steps);
    }

    private long poundsFor(GiverTier tier) {
        return switch (tier) {
            case SILVER -> silver;
            case GOLD -> gold;
            case DIAMOND -> diamond;
            default -> 0;
        };
    }
}
