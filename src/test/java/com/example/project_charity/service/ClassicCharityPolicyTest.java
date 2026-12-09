package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClassicCharityPolicyTest {

    private final ClassicCharityPolicy policy = new ClassicCharityPolicy();

    private static CharityDetailsResponse charity(String name, String status, String... whatCodes) {
        List<Classification> classifications = Arrays.stream(whatCodes)
                .map(code -> new Classification("What", code, "desc " + code))
                .toList();
        return CharityDetailsResponse.builder()
                .registeredNumber(1L).name(name).registrationStatus(status).classifications(classifications)
                .build();
    }

    @Test
    void keepsOrdinaryRegisteredCharity() {
        assertThat(policy.passesDetailChecks(charity("Hometown Food Bank", "R", "105"))).isTrue();
    }

    @Test
    void keepsFaithBasedAidCharity() {
        assertThat(policy.passesDetailChecks(charity("Christian Aid", "R", "108", "105", "106"))).isTrue();
    }

    @Test
    void keepsEducationCharityThatIsNotASchool() {
        assertThat(policy.passesDetailChecks(charity("Reading Is Fun", "R", "102"))).isTrue();
    }

    @Test
    void excludesRemovedCharity() {
        assertThat(policy.passesDetailChecks(charity("Hometown Food Bank", "RM", "105"))).isFalse();
    }

    @Test
    void excludesMissingStatus() {
        assertThat(policy.passesDetailChecks(charity("Hometown Food Bank", null, "105"))).isFalse();
    }

    @Test
    void excludesPrivateSchools() {
        assertThat(policy.passesDetailChecks(charity("Eton College", "R", "102"))).isFalse();
        assertThat(policy.passesDetailChecks(charity("THE MANOR PREPARATORY SCHOOL TRUST", "R", "102", "101"))).isFalse();
    }

    @Test
    void excludesMainlyReligiousBodies() {
        assertThat(policy.passesDetailChecks(charity("St Mary's Parochial Church Council", "R", "108"))).isFalse();
        assertThat(policy.passesDetailChecks(charity("Central Mosque", "R", "108", "101"))).isFalse();
    }

    @Test
    void excludesUniversitiesAndHealthBodies() {
        assertThat(policy.passesDetailChecks(charity("Royal Free Hospital Charity", "R", "103"))).isFalse();
        assertThat(policy.passesDetailChecks(charity("Leeds NHS Trust Charitable Fund", "R", "103"))).isFalse();
        assertThat(policy.passesDetailChecks(charity("University of Somewhere", "R", "102"))).isFalse();
    }

    @Test
    void excludesOnlyGrantMakersNamedTrustOrFoundation() {
        assertThat(policy.isGrantMakingTrust(charity("The Smith Family Trust", "R", "105"), true)).isTrue();
        assertThat(policy.isGrantMakingTrust(charity("Jones Foundation", "R", "105"), true)).isTrue();
        assertThat(policy.isGrantMakingTrust(charity("Cancer Research UK", "R", "103"), true)).isFalse();
        assertThat(policy.isGrantMakingTrust(charity("National Trust", "R", "112"), false)).isFalse();
    }

    @Test
    void onlyTrustAndFoundationNamesNeedTheGrantsCheck() {
        assertThat(policy.mightBeGrantMakingTrust(charity("Canal & River Trust", "R", "112"))).isTrue();
        assertThat(policy.mightBeGrantMakingTrust(charity("Trustworthy Pets", "R", "111"))).isFalse();
        assertThat(policy.mightBeGrantMakingTrust(charity("OXFAM", "R", "105"))).isFalse();
    }
}
