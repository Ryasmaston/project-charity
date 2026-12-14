package com.example.project_charity.service;

import com.example.project_charity.service.GiverTierThresholds.Standing;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GiverTierThresholdsTest {

    private final GiverTierThresholds thresholds = new GiverTierThresholds();

    // Defaults: Bronze £50, Silver £250, Gold £1,000, Diamond £5,000. Reaching a threshold exactly counts.
    @Test
    void tiersStartExactlyAtTheirThresholds() {
        assertThat(thresholds.tierFor(0)).isEqualTo(GiverTier.NONE);
        assertThat(thresholds.tierFor(4_999)).isEqualTo(GiverTier.NONE);
        assertThat(thresholds.tierFor(5_000)).isEqualTo(GiverTier.BRONZE);
        assertThat(thresholds.tierFor(24_999)).isEqualTo(GiverTier.BRONZE);
        assertThat(thresholds.tierFor(25_000)).isEqualTo(GiverTier.SILVER);
        assertThat(thresholds.tierFor(99_999)).isEqualTo(GiverTier.SILVER);
        assertThat(thresholds.tierFor(100_000)).isEqualTo(GiverTier.GOLD);
        assertThat(thresholds.tierFor(499_999)).isEqualTo(GiverTier.GOLD);
        assertThat(thresholds.tierFor(500_000)).isEqualTo(GiverTier.DIAMOND);
        assertThat(thresholds.tierFor(10_000_000)).isEqualTo(GiverTier.DIAMOND);
    }

    @Test
    void standingSaysHowFarItIsToTheNextTier() {
        assertThat(thresholds.standingFor(0)).isEqualTo(new Standing(GiverTier.NONE, 0, GiverTier.BRONZE, 5_000));
        assertThat(thresholds.standingFor(124_000)).isEqualTo(new Standing(GiverTier.GOLD, 124_000, GiverTier.DIAMOND, 376_000));
    }

    @Test
    void diamondIsTheTopTier() {
        Standing top = thresholds.standingFor(600_000);

        assertThat(top).isEqualTo(new Standing(GiverTier.DIAMOND, 600_000, null, 0));
        assertThat(top.topTier()).isTrue();
        assertThat(thresholds.standingFor(5_000).topTier()).isFalse();
    }

    // giving.tiers.* properties change the amounts (in pounds)
    @Test
    void thresholdsCanBeChanged() {
        thresholds.setGold(500);

        assertThat(thresholds.tierFor(50_000)).isEqualTo(GiverTier.GOLD);
        assertThat(thresholds.standingFor(30_000).toNextPence()).isEqualTo(20_000);
    }

    @Test
    void namesLabelsAndRingClasses() {
        assertThat(GiverTier.GOLD.getLabel()).isEqualTo("Gold giver");
        assertThat(GiverTier.DIAMOND.getCssClass()).isEqualTo("tier-diamond");
        assertThat(GiverTier.NONE.getLabel()).isNull();
        assertThat(GiverTier.NONE.getCssClass()).isNull();
    }
}
