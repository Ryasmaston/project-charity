package com.example.project_charity.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * How much a user must have given in total (lifetime, in whole pounds) to reach each giver tier.
 * Override with giving.tiers.* properties, e.g. giving.tiers.gold=500, to suit the data.
 */
@Getter
@Setter
@Component
@ConfigurationProperties("giving.tiers")
public class GiverTierThresholds {

    private long bronze = 50;
    private long silver = 250;
    private long gold = 1_000;
    private long diamond = 5_000;

    /**
     * Where a user stands: their tier, and the next one with how much more it needs.
     * @param nextTier  null at the top tier
     * @param toNextPence 0 at the top tier
     */
    public record Standing(GiverTier tier, long totalGivenPence, GiverTier nextTier, long toNextPence) {
        public boolean topTier() {
            return nextTier == null;
        }
    }

    public GiverTier tierFor(long totalGivenPence) {
        return standingFor(totalGivenPence).tier();
    }

    public Standing standingFor(long totalGivenPence) {
        GiverTier[] tiers = {GiverTier.BRONZE, GiverTier.SILVER, GiverTier.GOLD, GiverTier.DIAMOND};
        long[] pence = {bronze * 100, silver * 100, gold * 100, diamond * 100};
        GiverTier tier = GiverTier.NONE;
        for (int i = 0; i < tiers.length; i++) {
            if (totalGivenPence < pence[i]) {
                return new Standing(tier, totalGivenPence, tiers[i], pence[i] - totalGivenPence);
            }
            tier = tiers[i];
        }
        return new Standing(tier, totalGivenPence, null, 0);
    }
}
