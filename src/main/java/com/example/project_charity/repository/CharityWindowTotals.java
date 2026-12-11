package com.example.project_charity.repository;

/** One charity's donation totals within a time window. */
public record CharityWindowTotals(Long charityId, String name, Long amountPence, Long donors, Long donations) {
}
