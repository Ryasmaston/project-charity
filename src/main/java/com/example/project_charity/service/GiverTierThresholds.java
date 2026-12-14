package com.example.project_charity.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
     * One thing a tier needs, for the tier ladder on Your giving.
     *
     * @param href        where it's done; null when there's nowhere to send the user (money given)
     * @param givenPence  for a money requirement: how much of it is given, capped at the target
     * @param targetPence for a money requirement: the amount needed; 0 for any other requirement
     */
    public record Requirement(String label, boolean done, String href, long givenPence, long targetPence) {

        public boolean money() {
            return targetPence > 0;
        }

        /** A money requirement's progress, e.g. "£212.50 of £1,000"; null for any other requirement */
        public String progressText() {
            return money() ? Money.format(givenPence) + " of " + String.format(Locale.UK, "£%,d", targetPence / 100) : null;
        }

        /** How far along a money requirement is, 0 to 100 */
        public int percent() {
            return money() ? (int) (givenPence * 100 / targetPence) : (done ? 100 : 0);
        }
    }

    /**
     * One tier on the ladder.
     *
     * @param earned the user's tier is this one or higher
     * @param next   this is the tier the user is working towards
     */
    public record Rung(GiverTier tier, boolean earned, boolean next, List<Requirement> requirements) {
    }

    /**
     * Where a user stands: their tier, and what's missing for the next one.
     *
     * @param nextTier      null at the top tier
     * @param toNextPence   how much more to give for the next tier; 0 when the money's there, or the next is Bronze
     * @param needsSchedule the next tier needs a scheduled donation, and the user hasn't set one up
     * @param steps         all four Getting started steps, in order, each done or not
     * @param ladder        every tier from Bronze to Diamond, with what each needs and what's done
     */
    public record Standing(GiverTier tier, long totalGivenPence, GiverTier nextTier, long toNextPence,
                           boolean needsSchedule, List<StepStatus> steps, List<Rung> ladder) {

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
        return new Standing(tier, totalGivenPence, next, toNext, needsSchedule, steps,
                ladder(tier, next, totalGivenPence, hasSchedule, steps));
    }

    private List<Rung> ladder(GiverTier tier, GiverTier next, long totalGivenPence, boolean hasSchedule,
                              List<StepStatus> steps) {
        List<Rung> rungs = new ArrayList<>();
        rungs.add(new Rung(GiverTier.BRONZE, tier.compareTo(GiverTier.BRONZE) >= 0, next == GiverTier.BRONZE,
                steps.stream().map(s -> new Requirement(s.step().getLabel(), s.done(), s.step().getHref(), 0, 0))
                        .toList()));
        for (GiverTier rung : List.of(GiverTier.SILVER, GiverTier.GOLD, GiverTier.DIAMOND)) {
            long target = poundsFor(rung) * 100;
            rungs.add(new Rung(rung, tier.compareTo(rung) >= 0, next == rung, List.of(
                    new Requirement(String.format(Locale.UK, "£%,d given", poundsFor(rung)), totalGivenPence >= target, null,
                            Math.min(totalGivenPence, target), target),
                    new Requirement("A scheduled donation", hasSchedule, "/profile#schedules", 0, 0))));
        }
        return rungs;
    }

    /** One donation, for working out when tiers were earned */
    public record Gift(Instant at, long pence) {
    }

    /**
     * When each tier was first earned, worked out by replaying the user's donations and milestones in date order.
     * Tiers only go up, so a tier is earned when all of its requirements are first met, or when a higher tier is
     * (Silver without Bronze's steps earns Bronze then too). Tiers not earned yet are left out.
     *
     * @param gifts      every donation the user has made, in any order
     * @param milestones when each milestone was first reached
     */
    public Map<GiverTier, Instant> earnedDates(List<Gift> gifts, Map<Milestone, Instant> milestones) {
        Instant firstGift = gifts.stream().map(Gift::at).min(Comparator.naturalOrder()).orElse(null);
        Map<GiverTier, Instant> met = new EnumMap<>(GiverTier.class);

        // Bronze: the three step milestones and a first donation
        List<Instant> bronzeParts = new ArrayList<>();
        bronzeParts.add(firstGift);
        for (GettingStartedStep step : GettingStartedStep.values()) {
            if (step.getMilestone() != null) bronzeParts.add(milestones.get(step.getMilestone()));
        }
        put(met, GiverTier.BRONZE, latest(bronzeParts));

        // Silver and up: the moment the running total reaches the amount, and a schedule
        Instant schedule = milestones.get(Milestone.SET_UP_SCHEDULE);
        List<Gift> inOrder = gifts.stream().sorted(Comparator.comparing(Gift::at)).toList();
        for (GiverTier tier : List.of(GiverTier.SILVER, GiverTier.GOLD, GiverTier.DIAMOND)) {
            put(met, tier, latest(Arrays.asList(reachedTotal(inOrder, poundsFor(tier) * 100), schedule)));
        }

        // Earned at the earliest of its own date and every higher tier's
        Map<GiverTier, Instant> earned = new EnumMap<>(GiverTier.class);
        Instant earliest = null;
        for (GiverTier tier : List.of(GiverTier.DIAMOND, GiverTier.GOLD, GiverTier.SILVER, GiverTier.BRONZE)) {
            Instant at = met.get(tier);
            if (at != null && (earliest == null || at.isBefore(earliest))) earliest = at;
            if (earliest != null) earned.put(tier, earliest);
        }
        return earned;
    }

    private static void put(Map<GiverTier, Instant> map, GiverTier tier, Instant at) {
        if (at != null) map.put(tier, at);
    }

    /** The latest of these, or null if any is missing (not every requirement is met) */
    private static Instant latest(List<Instant> parts) {
        if (parts.contains(null)) return null;
        return parts.stream().max(Comparator.naturalOrder()).orElse(null);
    }

    /** When the running total first reached this much, or null if it hasn't */
    private static Instant reachedTotal(List<Gift> inOrder, long pence) {
        long total = 0;
        for (Gift gift : inOrder) {
            total += gift.pence();
            if (total >= pence) return gift.at();
        }
        return null;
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
