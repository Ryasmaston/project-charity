package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

import java.util.List;

/**
 * The parts of allcharitydetailsV2 this app uses: identity, status, latest finances, public contact
 * details, classifications, trustees, other names and areas of operation.
 * The activities text and spending breakdown aren't here: they come from charityoverview.
 */
@Builder(toBuilder = true)
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityDetailsResponse(
        @JsonProperty("reg_charity_number") Long registeredNumber,
        @JsonProperty("charity_name") String name,
        @JsonProperty("reg_status") String registrationStatus,
        @JsonProperty("charity_type") String charityType,
        @JsonProperty("date_of_registration") String dateOfRegistration,
        @JsonProperty("reporting_status") String reportingStatus,
        @JsonProperty("insolvent") Boolean insolvent,
        @JsonProperty("in_administration") Boolean inAdministration,
        @JsonProperty("interim_manager_ind") Boolean interimManager,
        @JsonProperty("latest_acc_fin_year_end_date") String latestYearEnd,
        @JsonProperty("latest_income") Long latestIncome,
        @JsonProperty("latest_expenditure") Long latestExpenditure,
        @JsonProperty("address_line_one") String addressLine1,
        @JsonProperty("address_line_two") String addressLine2,
        @JsonProperty("address_line_three") String addressLine3,
        @JsonProperty("address_line_four") String addressLine4,
        @JsonProperty("address_line_five") String addressLine5,
        @JsonProperty("address_post_code") String postcode,
        @JsonProperty("phone") String phone,
        @JsonProperty("email") String email,
        @JsonProperty("web") String website,
        @JsonProperty("who_what_where") List<Classification> classifications,
        @JsonProperty("trustee_names") List<TrusteeName> trustees,
        @JsonProperty("other_names") List<OtherName> otherNames,
        @JsonProperty("CharityAoOCountryContinent") List<Country> countries,
        @JsonProperty("CharityAoOLocalAuthority") List<LocalAuthority> localAuthorities,
        @JsonProperty("CharityAoORegion") List<Region> regions) {

    public CharityDetailsResponse {
        classifications = classifications == null ? List.of() : classifications;
        trustees = trustees == null ? List.of() : trustees;
        otherNames = otherNames == null ? List.of() : otherNames;
        countries = countries == null ? List.of() : countries;
        localAuthorities = localAuthorities == null ? List.of() : localAuthorities;
        regions = regions == null ? List.of() : regions;
    }

    /** One "who / what / how" classification of a charity. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Classification(
            @JsonProperty("classification_type") String type,
            @JsonProperty("classification_code") String code,
            @JsonProperty("classification_desc") String description) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TrusteeName(@JsonProperty("trustee_name") String name) {}

    /** nameType: W = working name, O = old name. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OtherName(@JsonProperty("other_name") String name, @JsonProperty("name_type") String nameType) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Country(@JsonProperty("country") String country, @JsonProperty("continent") String continent) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LocalAuthority(@JsonProperty("local_authority") String name) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Region(@JsonProperty("region") String name) {}
}
