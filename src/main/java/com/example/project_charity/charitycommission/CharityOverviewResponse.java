package com.example.project_charity.charitycommission;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

import java.util.Map;

/**
 * The parts of charityoverview (the latest Annual Return) this app uses.
 * The many band_* pay fields land in otherFields; see payBands in CharityProfileService.
 */
@Builder(toBuilder = true)
@JsonIgnoreProperties(ignoreUnknown = true)
public record CharityOverviewResponse(
        @JsonProperty("activities") String activities,
        @JsonProperty("inc_donations_legacies") Long incomeDonationsAndLegacies,
        @JsonProperty("inc_charitable_activities") Long incomeCharitableActivities,
        @JsonProperty("inc_other_trading_activities") Long incomeTrading,
        @JsonProperty("inc_investments") Long incomeInvestments,
        @JsonProperty("inc_other") Long incomeOther,
        @JsonProperty("income_from_govt_contracts") Long incomeGovernmentContracts,
        @JsonProperty("income_from_govt_grants") Long incomeGovernmentGrants,
        @JsonProperty("exp_charitable_activities") Long spendingCharitableActivities,
        @JsonProperty("exp_raising_funds") Long spendingRaisingFunds,
        @JsonProperty("exp_other") Long spendingOther,
        @JsonProperty("employees") Long employees,
        @JsonProperty("volunteers") Long volunteers,
        @JsonProperty("trustees") Long trustees,
        @JsonProperty("employees_over_60k") Boolean employeesOver60k,
        @JsonAnySetter Map<String, Object> otherFields) {

    public CharityOverviewResponse {
        otherFields = otherFields == null ? Map.of() : otherFields;
    }
}
