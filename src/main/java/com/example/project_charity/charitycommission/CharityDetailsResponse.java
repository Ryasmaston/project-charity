package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** The parts of allcharitydetailsV2 this app uses. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityDetailsResponse(
        @JsonProperty("reg_charity_number") Long registeredNumber,
        @JsonProperty("charity_name") String name,
        @JsonProperty("reg_status") String registrationStatus,
        @JsonProperty("charity_type") String charityType,
        @JsonProperty("charity_activities") String activities,
        @JsonProperty("who_what_where") List<Classification> classifications) {

    public List<Classification> classifications() {
        return classifications == null ? List.of() : classifications;
    }
}
