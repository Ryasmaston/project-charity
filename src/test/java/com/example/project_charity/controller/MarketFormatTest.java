package com.example.project_charity.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class MarketFormatTest {

    static Stream<Arguments> cases() {
        return Stream.of(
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
