package com.example.project_charity.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarketViewTest {

    @Test
    void parsesPopularAndRisingIgnoringCase() {
        assertThat(MarketView.parse("popular")).contains(MarketView.POPULAR);
        assertThat(MarketView.parse("RISING")).contains(MarketView.RISING);
    }

    @Test
    void unknownValueIsEmpty() {
        assertThat(MarketView.parse("bogus")).isEmpty();
        assertThat(MarketView.parse(null)).isEmpty();
    }
}
