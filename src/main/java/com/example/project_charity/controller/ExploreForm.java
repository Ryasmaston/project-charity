package com.example.project_charity.controller;

/**
 * The Advanced search form, as submitted. Everything is kept as text so the page can show it again unchanged and
 * explain bad input instead of showing an error page. Blank means "any".
 */
public record ExploreForm(String category, String beneficiary, String area) {
}
