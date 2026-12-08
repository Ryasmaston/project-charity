package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Small responses from the Register API endpoints that only feed one section of the charity page.
 * The bigger, widely used responses (CharityDetailsResponse, CharityOverviewResponse,
 * CharitySearchResult) keep their own files.
 */
public final class RegisterResponses {

    private RegisterResponses() {
    }

    /** One year of charityfinancialhistory. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FinancialYearResponse(
            @JsonProperty("financial_period_end_date") String periodEnd,
            @JsonProperty("income") Long income,
            @JsonProperty("expenditure") Long expenditure) {
    }

    /** One row of charitypolicyinformation, e.g. "Safeguarding vulnerable beneficiaries". */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PolicyResponse(@JsonProperty("policy_desc") String description) {
    }

    /** charitygoverningdocument: what the charity was set up to do, and where. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GoverningDocumentResponse(
            @JsonProperty("charitable_objects") String charitableObjects,
            @JsonProperty("area_of_benefit") String areaOfBenefit) {
    }

    /** charitygovernanceinformation. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GovernanceResponse(@JsonProperty("gift_aid") Boolean giftAid) {
    }

    /** One row of charityregulatoryreport, e.g. an official warning or inquiry report. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RegulatoryReportResponse(
            @JsonProperty("report_name") String name,
            @JsonProperty("report_location") String url,
            @JsonProperty("date_published") String datePublished) {
    }

    /** One row of CharityOtherRegulators, e.g. Ofsted or the Care Quality Commission. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OtherRegulatorResponse(
            @JsonProperty("regulator_desc") String name,
            @JsonProperty("regulator_web") String website) {
    }
}
