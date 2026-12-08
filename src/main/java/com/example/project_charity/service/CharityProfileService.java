package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityContactResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.charitycommission.Classification;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Builds charity pages from the Charity Commission API, only for classic charities. */
@Service
public class CharityProfileService {

    /** Each search result costs up to three (cached) API calls, so only check the top few. */
    static final int MAX_SEARCH_RESULTS = 10;

    private final CharityCommissionClient client;
    private final ClassicCharityPolicy policy;

    public CharityProfileService(CharityCommissionClient client, ClassicCharityPolicy policy) {
        this.client = client;
        this.policy = policy;
    }

    /** The charity's page data, or empty if it doesn't exist or isn't a classic charity. */
    public Optional<CharityProfile> findClassicCharity(long registeredNumber) {
        Optional<CharityDetailsResponse> details = client.getCharityDetails(registeredNumber)
                .filter(policy::passesDetailChecks);
        if (details.isEmpty() || client.isPrimarilyGrantMaking(registeredNumber)) {
            return Optional.empty();
        }
        CharityContactResponse contact = client.getContactInformation(registeredNumber).orElse(null);
        return Optional.of(toProfile(registeredNumber, details.get(), contact));
    }

    /** Name search, keeping only classic charities. */
    public List<CharitySearchResult> searchClassic(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return client.searchByName(query.trim()).stream()
                .filter(r -> r.registeredNumber() != null)
                .filter(r -> ClassicCharityPolicy.REGISTERED.equalsIgnoreCase(r.registrationStatus()))
                .filter(r -> r.suffix() == null || r.suffix() == 0)
                .limit(MAX_SEARCH_RESULTS)
                .filter(r -> findClassicCharity(r.registeredNumber()).isPresent())
                .toList();
    }

    private static CharityProfile toProfile(long number, CharityDetailsResponse d, CharityContactResponse c) {
        String address = null;
        String phone = null;
        String email = null;
        String website = null;
        if (c != null) {
            address = Stream.of(c.addressLine1(), c.addressLine2(), c.addressLine3(),
                            c.addressLine4(), c.addressLine5(), c.postcode())
                    .map(CharityProfileService::blankToNull)
                    .filter(Objects::nonNull)
                    .collect(Collectors.collectingAndThen(Collectors.joining(", "), CharityProfileService::blankToNull));
            phone = blankToNull(c.phone());
            email = blankToNull(c.email());
            website = toLink(c.website());
        }
        return new CharityProfile(number, d.name().trim(), blankToNull(d.activities()),
                address, phone, email, website,
                descriptions(d, "What"), descriptions(d, "Who"), descriptions(d, "How"));
    }

    private static List<String> descriptions(CharityDetailsResponse d, String type) {
        return d.classifications().stream()
                .filter(c -> type.equalsIgnoreCase(c.type()))
                .map(Classification::description)
                .map(CharityProfileService::blankToNull)
                .filter(Objects::nonNull)
                .toList();
    }

    /** The register stores websites like "www.oxfam.org.uk"; make them clickable. */
    private static String toLink(String web) {
        String w = blankToNull(web);
        if (w == null) {
            return null;
        }
        return w.matches("(?i)^https?://.*") ? w : "https://" + w;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
