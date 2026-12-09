package com.example.project_charity.register;

/** One registered main charity from the register extract: all fuzzy search needs. */
public record RegisterCharity(long registeredNumber, String name, Long latestIncome) {
}
