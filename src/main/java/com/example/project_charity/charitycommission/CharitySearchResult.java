package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One row of searchCharityName. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharitySearchResult(
        @JsonProperty("reg_charity_number") Long registeredNumber,
        @JsonProperty("group_subsid_suffix") Integer suffix,
        @JsonProperty("charity_name") String name,
        @JsonProperty("reg_status") String registrationStatus) {
}
