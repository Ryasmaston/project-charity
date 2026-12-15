package com.example.project_charity.service;

import com.example.project_charity.model.CharityInitials;
import lombok.Builder;

import java.util.List;
import java.util.Map;

/**
 * Everything the charity page template shows, already tidied up.
 * Blank text and missing sections are null; missing lists are empty.
 */
@Builder(toBuilder = true)
public record CharityProfile(
        long registeredNumber,
        String name,
        String charityType,
        String registeredSince,
        List<String> otherNames,
        List<String> warnings,
        String activities,
        List<String> whatItDoes,
        List<String> whoItHelps,
        List<String> howItHelps,
        List<String> areasInUk,
        Map<String, List<String>> countriesByContinent,
        String charitableObjects,
        String areaOfBenefit,
        String address,
        String phone,
        String email,
        String website,
        Boolean giftAid,
        Finances finances,
        List<Share> spending,
        List<Share> incomeSources,
        Long governmentFunding,
        List<FinancialYear> history,
        People people,
        List<PayBand> payBands,
        List<String> trustees,
        List<String> policies,
        List<Link> otherRegulators,
        List<Report> regulatoryReports) {

    public CharityProfile {
        otherNames = orEmpty(otherNames);
        warnings = orEmpty(warnings);
        whatItDoes = orEmpty(whatItDoes);
        whoItHelps = orEmpty(whoItHelps);
        howItHelps = orEmpty(howItHelps);
        areasInUk = orEmpty(areasInUk);
        countriesByContinent = countriesByContinent == null ? Map.of() : countriesByContinent;
        spending = orEmpty(spending);
        incomeSources = orEmpty(incomeSources);
        history = orEmpty(history);
        payBands = orEmpty(payBands);
        trustees = orEmpty(trustees);
        policies = orEmpty(policies);
        otherRegulators = orEmpty(otherRegulators);
        regulatoryReports = orEmpty(regulatoryReports);
    }

    public boolean hasContactDetails() {
        return address != null || phone != null || email != null || website != null;
    }

    public boolean hasWhereItWorks() {
        return !areasInUk.isEmpty() || !countriesByContinent.isEmpty() || areaOfBenefit != null;
    }

    /** For the circle by the name in the page header. */
    public String initials() {
        return CharityInitials.of(name);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    /** Latest reported year, e.g. year end "31 March 2024". */
    public record Finances(String yearEnd, Long income, Long expenditure) {}

    /** One slice of income or spending; percent is of the total of all slices. */
    public record Share(String label, long amount, int percent) {}

    /** One year of history; the widths (0-100) size the bars relative to the biggest figure shown. */
    public record FinancialYear(String yearEnd, long income, long expenditure, int incomeWidth, int expenditureWidth) {}

    public record People(Long employees, Long volunteers, Long trustees) {}

    /** e.g. "£60,001 – £70,000" with the number of staff paid in that band. */
    public record PayBand(String label, long count) {}

    public record Link(String name, String url) {}

    public record Report(String name, String url, String published) {}
}
