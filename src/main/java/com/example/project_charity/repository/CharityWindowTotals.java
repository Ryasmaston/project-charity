package com.example.project_charity.repository;

/** One charity's donation totals within a time window. */
public record CharityWindowTotals(Long charityId, String name, Long points, Long donors, Long donations) {
}
