package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** The parts of charityoverview this app uses. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityOverviewResponse(@JsonProperty("activities") String activities) {
}
