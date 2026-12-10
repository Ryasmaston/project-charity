package com.example.project_charity.controller;

/**
 * The Explore page's search form, as submitted. Everything is kept as text so the page can show it again
 * unchanged and explain bad input instead of showing an error page. Blank means "any"; an unticked checkbox is null.
 */
public record ExploreForm(String category, String beneficiary, String area, String minIncome, String maxIncome,
                          String sort, Boolean includeNotInGoodStanding, Boolean includeNonClassic) {
}
