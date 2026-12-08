package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** The parts of allcharitydetailsV2 this app uses: identity, status, public contact details and classifications. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityDetailsResponse(
        @JsonProperty("reg_charity_number") Long registeredNumber,
        @JsonProperty("charity_name") String name,
        @JsonProperty("reg_status") String registrationStatus,
        @JsonProperty("charity_type") String charityType,
        @JsonProperty("address_line_one") String addressLine1,
        @JsonProperty("address_line_two") String addressLine2,
        @JsonProperty("address_line_three") String addressLine3,
        @JsonProperty("address_line_four") String addressLine4,
        @JsonProperty("address_line_five") String addressLine5,
        @JsonProperty("address_post_code") String postcode,
        @JsonProperty("phone") String phone,
        @JsonProperty("email") String email,
        @JsonProperty("web") String website,
        @JsonProperty("who_what_where") List<Classification> classifications) {

    public List<Classification> classifications() {
        return classifications == null ? List.of() : classifications;
    }
}
