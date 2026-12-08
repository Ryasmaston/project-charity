package com.example.project_charity.charitycommission;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Thin client for the Charity Commission Register of Charities API.
 * Every lookup is for the main charity (suffix 0), not its linked subsidiaries.
 * Results are cached (see spring.cache.caffeine.spec) so repeat page views don't hit the API.
 */
@Component
public class CharityCommissionClient {

    static final String KEY_HEADER = "Ocp-Apim-Subscription-Key";
    private static final int MAIN_CHARITY = 0;

    private final RestClient restClient;

    public CharityCommissionClient(
            @Value("${charity-commission.base-url}") String baseUrl,
            @Value("${charity-commission.api-key}") String apiKey) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                .defaultHeader(KEY_HEADER, apiKey)
                .build();
    }

    @Cacheable("charityDetails")
    public Optional<CharityDetailsResponse> getCharityDetails(long registeredNumber) {
        return lookup(() -> restClient.get()
                .uri("/allcharitydetailsV2/{number}/{suffix}", registeredNumber, MAIN_CHARITY)
                .retrieve()
                .body(CharityDetailsResponse.class))
                .filter(d -> d.name() != null);
    }

    @Cacheable("charityContact")
    public Optional<CharityContactResponse> getContactInformation(long registeredNumber) {
        return lookup(() -> restClient.get()
                .uri("/charitycontactinformation/{number}/{suffix}", registeredNumber, MAIN_CHARITY)
                .retrieve()
                .body(CharityContactResponse.class));
    }

    /** True when the Commission records the charity's primary purpose as grant making. */
    @Cacheable("charityGrants")
    public boolean isPrimarilyGrantMaking(long registeredNumber) {
        return lookup(() -> restClient.get()
                .uri("/checkprimarygrants/{number}/{suffix}", registeredNumber, MAIN_CHARITY)
                .retrieve()
                .body(JsonNode.class))
                .map(CharityCommissionClient::firstBoolean)
                .orElse(false);
    }

    @Cacheable("charitySearch")
    public List<CharitySearchResult> searchByName(String name) {
        return lookup(() -> restClient.get()
                .uri("/searchCharityName/{name}", name)
                .retrieve()
                .body(new ParameterizedTypeReference<List<CharitySearchResult>>() {}))
                .orElse(List.of());
    }

    private static <T> Optional<T> lookup(Supplier<T> call) {
        try {
            return Optional.ofNullable(call.get());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw new CharityCommissionUnavailableException("Charity Commission API call failed", e);
        }
    }

    /** checkprimarygrants may answer with a bare boolean or an object holding one; accept either. */
    private static boolean firstBoolean(JsonNode node) {
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        for (JsonNode child : node.values()) {
            if (child.isBoolean()) {
                return child.booleanValue();
            }
        }
        return false;
    }
}
