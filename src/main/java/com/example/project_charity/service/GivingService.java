package com.example.project_charity.service;

import com.example.project_charity.market.MarketDataService;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.CharityInitials;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.GivingPortfolio.CauseGiving;
import com.example.project_charity.service.GivingPortfolio.CharityGiving;
import com.example.project_charity.service.GivingPortfolio.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

// The "Your giving" page: a user's donations summed up by charity, by cause and over time, plus their schedules
@Service
public class GivingService {

    static final String NOT_CLASSIFIED = "Not classified";
    static final String OTHER = "Other";
    // Same as the pie charts' colours (static/js/pie-chart.js): beyond that, the smallest go into "Other"
    static final int MAX_SLICES = 8;
    static final int UPCOMING_SHOWN = 5;
    static final int RECENT_SHOWN = 10;

    /** One donation in the "Recent donations" list. charityNumber is null for a charity not on the register. */
    public record RecentDonation(String charityName, Long charityNumber, long amountPence, Instant createdAt,
                                 String message) {
        /** For its avatar (fragments/charity-avatar.html) */
        public String initials() {
            return CharityInitials.of(charityName);
        }
    }

    private final TransactionService transactionService;
    private final ScheduledDonationService scheduledDonationService;
    private final MarketDataService marketDataService;
    private final GiverTierThresholds tierThresholds;
    private final UserRepository userRepository;
    private final Clock clock;

    public GivingService(TransactionService transactionService, ScheduledDonationService scheduledDonationService,
                         MarketDataService marketDataService, GiverTierThresholds tierThresholds,
                         UserRepository userRepository, Clock clock) {
        this.transactionService = transactionService;
        this.scheduledDonationService = scheduledDonationService;
        this.marketDataService = marketDataService;
        this.tierThresholds = tierThresholds;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public GivingPortfolio portfolioFor(Long userId) {
        List<Transaction> donations = transactionService.donationsBy(userId).stream()
                .filter(t -> t.getCharity() != null && t.getAmountPence() != null)
                .toList();
        List<CharityGiving> byCharity = byCharity(donations);
        List<CauseGiving> byCause = byCause(byCharity);
        List<ScheduleSummary> active = scheduledDonationService.summariesFor(userId).stream()
                .filter(ScheduleSummary::active).toList();
        long totalGiven = byCharity.stream().mapToLong(CharityGiving::totalPence).sum();

        return new GivingPortfolio(
                totalGiven,
                donations.size(),
                byCharity.size(),
                monthlyPence(active),
                byCharity,
                byCause,
                allocation(byCharity.stream().map(c -> new Slice(c.name(), c.totalPence(), 0,
                        c.charityNumber() == null ? null : "/charities/" + c.charityNumber(), false)).toList()),
                allocation(byCause.stream().map(c -> new Slice(c.label(), c.totalPence(), 0, null,
                        NOT_CLASSIFIED.equals(c.label()))).toList()),
                DonationTimeline.of(donations, clock.instant()),
                active.stream()
                        .filter(s -> s.nextRunOn() != null)
                        .sorted(Comparator.comparing(ScheduleSummary::nextRunOn))
                        .limit(UPCOMING_SHOWN)
                        .toList(),
                tierThresholds.standingFor(totalGiven, Milestone.fromNames(userRepository.milestoneNames(userId))),
                tierThresholds.earnedDates(
                        donations.stream().map(t -> new GiverTierThresholds.Gift(t.getCreatedAt(), t.getAmountPence())).toList(),
                        milestonesReached(userId)));
    }

    // The user's latest donations, newest first, with the message they added (if any)
    @Transactional(readOnly = true)
    public List<RecentDonation> recentDonationsFor(Long userId) {
        return transactionService.donationsBy(userId).stream()
                .filter(t -> t.getCharity() != null && t.getAmountPence() != null)
                .limit(RECENT_SHOWN)
                .map(t -> new RecentDonation(t.getCharity().getName(), t.getCharity().getCharityNumber(),
                        t.getAmountPence(), t.getCreatedAt(), t.getMessage()))
                .toList();
    }

    // The Gift Aid charities can claim on the user's donations: 25% of the eligible ones
    @Transactional(readOnly = true)
    public long giftAidPenceFor(Long userId) {
        return Money.giftAid(transactionService.donationsBy(userId).stream()
                .filter(t -> t.isGiftAid() && t.getAmountPence() != null)
                .mapToLong(Transaction::getAmountPence)
                .sum());
    }

    // Largest total first (then A-Z), with each charity's number of donations and latest one
    // When each known milestone was reached; names no longer in Milestone are skipped
    private Map<Milestone, Instant> milestonesReached(Long userId) {
        Map<Milestone, Instant> reached = new EnumMap<>(Milestone.class);
        for (UserRepository.MilestoneReached m : userRepository.milestonesReached(userId)) {
            Milestone.fromNames(List.of(m.getMilestone())).forEach(known -> reached.put(known, m.getReachedAt()));
        }
        return reached;
    }

    private static List<CharityGiving> byCharity(List<Transaction> donations) {
        Map<Long, List<Transaction>> grouped = new LinkedHashMap<>();
        donations.forEach(t -> grouped.computeIfAbsent(t.getCharity().getId(), id -> new ArrayList<>()).add(t));
        return grouped.values().stream().map(ts -> {
                    Charity charity = ts.getFirst().getCharity();
                    return new CharityGiving(charity.getId(), charity.getName(), charity.getCharityNumber(),
                            ts.stream().mapToLong(Transaction::getAmountPence).sum(), ts.size(),
                            ts.stream().map(Transaction::getCreatedAt).filter(Objects::nonNull)
                                    .max(Comparator.naturalOrder()).orElse(null));
                })
                .sorted(Comparator.comparingLong(CharityGiving::totalPence).reversed()
                        .thenComparing(CharityGiving::name, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    // Each charity's total shared evenly between its "What" causes; any pence left over go to its first cause,
    // so the causes add up to exactly what was given. Charities without causes count as "Not classified".
    private List<CauseGiving> byCause(List<CharityGiving> byCharity) {
        Map<Long, List<CharityCategory>> causes = marketDataService.causesOf(byCharity.stream()
                .map(CharityGiving::charityNumber).filter(Objects::nonNull).distinct().toList());
        Map<String, Long> totals = new LinkedHashMap<>();
        for (CharityGiving charity : byCharity) {
            List<CharityCategory> its = charity.charityNumber() == null
                    ? List.of() : causes.getOrDefault(charity.charityNumber(), List.of());
            if (its.isEmpty()) {
                totals.merge(NOT_CLASSIFIED, charity.totalPence(), Long::sum);
                continue;
            }
            long share = charity.totalPence() / its.size();
            long leftOver = charity.totalPence() % its.size();
            for (int i = 0; i < its.size(); i++) {
                totals.merge(its.get(i).getShortName(), share + (i == 0 ? leftOver : 0), Long::sum);
            }
        }
        return totals.entrySet().stream()
                .map(e -> new CauseGiving(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(CauseGiving::totalPence).reversed()
                        .thenComparing(CauseGiving::label))
                .toList();
    }

    // What the active schedules give in an average month: 52 weeks or 26 fortnights spread over 12 months
    private static long monthlyPence(List<ScheduleSummary> active) {
        double monthly = 0;
        for (ScheduleSummary s : active) {
            monthly += switch (s.frequency()) {
                case WEEKLY -> s.amountPence() * 52 / 12.0;
                case FORTNIGHTLY -> s.amountPence() * 26 / 12.0;
                case MONTHLY -> s.amountPence();
            };
        }
        return Math.round(monthly);
    }

    /**
     * The parts (largest first) as donut slices with whole percentages that add up to exactly 100, so the donut
     * is a full ring (pie-chart.js draws anything short of 100% as "Unassigned").
     * At most MAX_SLICES: beyond that, and any part too small to show as 1%, goes into a grey "Other" slice.
     * So does the OTHER cause, whose short name is also "Other", so the donut never has two.
     */
    static List<Slice> allocation(List<Slice> parts) {
        long total = parts.stream().mapToLong(Slice::pence).sum();
        if (total <= 0) {
            return List.of();
        }
        String otherCause = CharityCategory.OTHER.getShortName();
        List<Slice> named = new ArrayList<>(parts.stream().filter(s -> !otherCause.equals(s.label())).toList());
        long other = parts.stream().filter(s -> otherCause.equals(s.label())).mapToLong(Slice::pence).sum();
        int room = other > 0 ? MAX_SLICES - 1 : MAX_SLICES;
        if (named.size() > room) {
            List<Slice> rest = named.subList(MAX_SLICES - 1, named.size());
            other += rest.stream().mapToLong(Slice::pence).sum();
            rest.clear();
        }
        while (true) {
            List<Slice> all = new ArrayList<>(named);
            if (other > 0) {
                all.add(new Slice(OTHER, other, 0, null, true));
            }
            int[] percentages = wholePercentages(all.stream().mapToLong(Slice::pence).toArray(), total);
            // A named part that rounds to 0% would be invisible: fold it into "Other" and share out again
            int hidden = IntStream.range(0, named.size()).filter(i -> percentages[i] == 0).findFirst().orElse(-1);
            if (hidden >= 0) {
                other += named.remove(hidden).pence();
                continue;
            }
            List<Slice> slices = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) {
                Slice s = all.get(i);
                if (percentages[i] > 0) {   // only "Other" can be 0% here: it's left off
                    slices.add(new Slice(s.label(), s.pence(), percentages[i], s.href(), s.muted()));
                }
            }
            return slices;
        }
    }

    // Largest remainder: round every share down, then give the missing points to the biggest remainders
    private static int[] wholePercentages(long[] amounts, long total) {
        int[] result = new int[amounts.length];
        long[] remainders = new long[amounts.length];
        int given = 0;
        for (int i = 0; i < amounts.length; i++) {
            result[i] = (int) (amounts[i] * 100 / total);
            remainders[i] = amounts[i] * 100 % total;
            given += result[i];
        }
        Integer[] order = IntStream.range(0, amounts.length).boxed()
                .sorted(Comparator.comparingLong((Integer i) -> remainders[i]).reversed()).toArray(Integer[]::new);
        for (int k = 0; given < 100; k++, given++) {
            result[order[k % order.length]]++;
        }
        return result;
    }
}
