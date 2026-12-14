package com.example.project_charity.market;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/** The fields the market import reads from each register extract file (checked against the real files, Dec 2026). */
final class MarketExtractRows {

    static final String REGISTERED = "Registered";
    static final int MAIN_CHARITY = 0;

    private MarketExtractRows() {
    }

    /** Dates in the extract look like "2026-03-31T00:00:00". */
    static LocalDate date(String value) {
        return value == null || value.length() < 10 ? null : LocalDate.parse(value.substring(0, 10));
    }

    static Long pounds(Double value) {
        return value == null ? null : Math.round(value);
    }

    /** publicextract.charity.json */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CharityRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("linked_charity_number") Integer linkedNumber,
            @JsonProperty("charity_name") String name,
            @JsonProperty("charity_registration_status") String status,
            @JsonProperty("date_of_registration") String dateOfRegistration,
            @JsonProperty("charity_reporting_status") String reportingStatus,
            @JsonProperty("latest_acc_fin_period_end_date") String latestYearEnd,
            @JsonProperty("latest_income") Double latestIncome,
            @JsonProperty("latest_expenditure") Double latestExpenditure,
            @JsonProperty("charity_insolvent") Boolean insolvent,
            @JsonProperty("charity_in_administration") Boolean inAdministration,
            @JsonProperty("charity_gift_aid") Boolean giftAid,
            @JsonProperty("charity_contact_web") String website) {

        /** The same rule RegisterExtractImporter uses. */
        boolean isRegisteredMainCharity() {
            return registeredNumber != null && linkedNumber != null && linkedNumber == MAIN_CHARITY
                    && REGISTERED.equalsIgnoreCase(status) && name != null && !name.isBlank();
        }
    }

    /** publicextract.charity_classification.json */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ClassificationRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("linked_charity_number") Integer linkedNumber,
            @JsonProperty("classification_type") String type,
            @JsonProperty("classification_code") Integer code) {
    }

    /** publicextract.charity_area_of_operation.json */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AreaRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("linked_charity_number") Integer linkedNumber,
            @JsonProperty("geographic_area_description") String name) {
    }

    /** publicextract.charity_annual_return_history.json: one row per charity per financial year (main charities only). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AnnualReturnRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("fin_period_end_date") String yearEnd,
            @JsonProperty("total_gross_income") Double income,
            @JsonProperty("reporting_due_date") String dueDate,
            @JsonProperty("date_annual_return_received") String annualReturnReceived) {
    }

    /** publicextract.charity_policy.json: one row per policy a charity says it has. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PolicyRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("linked_charity_number") Integer linkedNumber,
            @JsonProperty("policy_name") String name) {
    }
}
