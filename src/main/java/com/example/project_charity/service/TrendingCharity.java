package com.example.project_charity.service;

/** One row of a market view. percentChange is null when the charity had no donations last week. */
public record TrendingCharity(
        int rank,
        Long charityId,
        String name,
        long penceThisWeek,
        long penceLastWeek,
        long donorsThisWeek,
        Double percentChange) {
}
