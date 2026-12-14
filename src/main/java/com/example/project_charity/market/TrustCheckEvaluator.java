package com.example.project_charity.market;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/**
 * A charity's trust checklist, using only the checks in use (MarketIndexThresholds.trust.checksInUse), in
 * TrustCheck order.
 */
@Component
public class TrustCheckEvaluator {

    static final ZoneId LONDON = ZoneId.of("Europe/London");

    /** The facts the checks need: the stored flags plus what's worked out on the day. */
    public record TrustFacts(boolean filesOnTime, boolean hasKeyPolicies, LocalDate dateOfRegistration,
                             boolean giftAid, BigDecimal incomeChangePct, boolean inGoodStanding) {
    }

    private final MarketIndexThresholds thresholds;
    private final Clock clock;

    public TrustCheckEvaluator(MarketIndexThresholds thresholds, Clock clock) {
        this.thresholds = thresholds;
        this.clock = clock;
    }

    /** Today's date in London, which the market rules (and the daily rotation) use. */
    static LocalDate londonToday(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), LONDON);
    }

    public List<TrustCheckResult> evaluate(TrustFacts facts) {
        List<TrustCheck> inUse = thresholds.getTrust().getChecksInUse();
        return Arrays.stream(TrustCheck.values())
                .filter(inUse::contains)
                .map(check -> new TrustCheckResult(check, passes(check, facts)))
                .toList();
    }

    private boolean passes(TrustCheck check, TrustFacts facts) {
        MarketIndexThresholds.Trust trust = thresholds.getTrust();
        return switch (check) {
            case FILES_ON_TIME -> facts.filesOnTime();
            case KEY_POLICIES -> facts.hasKeyPolicies();
            case ESTABLISHED -> facts.dateOfRegistration() != null && !facts.dateOfRegistration()
                    .isAfter(londonToday(clock).minusYears(trust.getEstablishedYears()));
            case GIFT_AID -> facts.giftAid();
            case STABLE_INCOME -> facts.incomeChangePct() != null
                    && facts.incomeChangePct().compareTo(trust.getStableIncomeMinChangePct()) >= 0;
            case IN_GOOD_STANDING -> facts.inGoodStanding();
        };
    }
}
