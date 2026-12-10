package com.example.project_charity.market;

/** One public index in the list: how many charities match it today (all of them, not just the first 50). */
public record IndexOverview(String id, String name, String description, int charityCount) {
}
