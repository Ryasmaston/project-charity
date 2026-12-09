package com.example.project_charity.service;

/** One row of a market view. percentChange is null when the charity had no points last week. */
public record TrendingCharity(
        int rank,
        Long charityId,
        String name,
        long pointsThisWeek,
        long pointsLastWeek,
        long donorsThisWeek,
        Double percentChange) {
}
