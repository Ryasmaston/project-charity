package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Decides whether a charity is a "classic" charity that gets a page on this site.
 * The Register has no "private school" or "religious body" flag, so the school, religious and
 * NHS rules are heuristics built on classification codes and the charity's name. Tune them here.
 */
@Component
public class ClassicCharityPolicy {

    static final String REGISTERED = "R";

    static final String WHAT = "What";
    static final String GENERAL_PURPOSES = "101";
    static final String EDUCATION = "102";
    static final String RELIGIOUS_ACTIVITIES = "108";

    private static final Pattern SCHOOL_NAME =
            Pattern.compile("\\b(school|college|academy|prep|preparatory)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRUST_OR_FOUNDATION_NAME =
            Pattern.compile("\\b(trust|foundation)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIVERSITY_OR_HEALTH_NAME =
            Pattern.compile("\\b(university|nhs|hospital|hospitals|health board)\\b", Pattern.CASE_INSENSITIVE);

    /** "What" code sets that mean the charity is mainly a religious body (church, parish, mosque...). */
    private static final Set<Set<String>> MAINLY_RELIGIOUS = Set.of(
            Set.of(RELIGIOUS_ACTIVITIES),
            Set.of(RELIGIOUS_ACTIVITIES, GENERAL_PURPOSES));

    /**
     * Status, private-school, religious and university/NHS checks: everything that needs only the
     * main details. Grant-making trusts are checked separately (see {@link #isGrantMakingTrust}),
     * because that needs an extra API call.
     */
    public boolean passesDetailChecks(CharityDetailsResponse details) {
        String name = details.name() == null ? "" : details.name();
        Set<String> whatCodes = details.classifications().stream()
                .filter(c -> WHAT.equalsIgnoreCase(c.type()))
                .map(Classification::code)
                .collect(Collectors.toSet());

        boolean registered = REGISTERED.equalsIgnoreCase(details.registrationStatus());
        boolean privateSchool = whatCodes.contains(EDUCATION) && SCHOOL_NAME.matcher(name).find();
        boolean mainlyReligious = MAINLY_RELIGIOUS.contains(whatCodes);
        boolean universityOrHealth = UNIVERSITY_OR_HEALTH_NAME.matcher(name).find();

        return registered && !privateSchool && !mainlyReligious && !universityOrHealth;
    }

    /** Only a name with "Trust" or "Foundation" can make a charity a grant-making trust; others skip the grants call. */
    public boolean mightBeGrantMakingTrust(CharityDetailsResponse details) {
        return details.name() != null && TRUST_OR_FOUNDATION_NAME.matcher(details.name()).find();
    }

    /**
     * Grant-making trusts and foundations are excluded, but big grant-funding charities such as
     * Cancer Research UK are kept: the name must say Trust or Foundation as well.
     */
    public boolean isGrantMakingTrust(CharityDetailsResponse details, boolean primarilyGrantMaking) {
        return primarilyGrantMaking && mightBeGrantMakingTrust(details);
    }
}
