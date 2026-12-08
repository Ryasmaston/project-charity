package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One "who / what / how" classification of a charity, as returned by the Register API. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Classification(
        @JsonProperty("classification_type") String type,
        @JsonProperty("classification_code") String code,
        @JsonProperty("classification_desc") String description) {
}
