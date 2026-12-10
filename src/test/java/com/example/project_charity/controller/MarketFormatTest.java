package com.example.project_charity.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class MarketFormatTest {

    static Stream<Arguments> cases() {
        return Stream.of(
                arguments("money", (Supplier<String>) () -> MarketFormat.money(44_980L), "£44,980"),
                arguments("money in millions", (Supplier<String>) () -> MarketFormat.money(339_366_904L), "£339,366,904"),
                arguments("no money", (Supplier<String>) () -> MarketFormat.money(null), "–"),
                arguments("rise", (Supplier<String>) () -> MarketFormat.percentChange(new BigDecimal("17.9")), "+17.9%"),
                arguments("fall", (Supplier<String>) () -> MarketFormat.percentChange(new BigDecimal("-14.1")), "−14.1%"),
                arguments("no change", (Supplier<String>) () -> MarketFormat.percentChange(BigDecimal.ZERO), "0.0%"),
                arguments("large rise", (Supplier<String>) () -> MarketFormat.percentChange(new BigDecimal("1234.5")), "+1,234.5%"),
                arguments("unknown change", (Supplier<String>) () -> MarketFormat.percentChange(null), "–"),
                arguments("size band", (Supplier<String>) () -> MarketFormat.sizeBand("10k-25k"), "£10k–£25k"),
                arguments("smallest band", (Supplier<String>) () -> MarketFormat.sizeBand("0-5k"), "£0–£5k"),
                arguments("top band", (Supplier<String>) () -> MarketFormat.sizeBand("over-10m"), "Over £10m"),
                arguments("no band", (Supplier<String>) () -> MarketFormat.sizeBand(null), "–"),
                arguments("more", (Supplier<String>) () -> MarketFormat.more(5, 3), "+2 more"),
                arguments("none more", (Supplier<String>) () -> MarketFormat.more(3, 3), null),
                arguments("count", (Supplier<String>) () -> MarketFormat.charityCount(43_551), "43,551 charities"),
                arguments("count of one", (Supplier<String>) () -> MarketFormat.charityCount(1), "1 charity")
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void formats(String description, Supplier<String> formatted, String expected) {
        assertThat(formatted.get()).isEqualTo(expected);
    }
}
