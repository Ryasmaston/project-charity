package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Public contact details from charitycontactinformation. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityContactResponse(
        @JsonProperty("address_line_one") String addressLine1,
        @JsonProperty("address_line_two") String addressLine2,
        @JsonProperty("address_line_three") String addressLine3,
        @JsonProperty("address_line_four") String addressLine4,
        @JsonProperty("address_line_five") String addressLine5,
        @JsonProperty("address_post_code") String postcode,
        @JsonProperty("phone") String phone,
        @JsonProperty("email") String email,
        @JsonProperty("web") String website) {
}
