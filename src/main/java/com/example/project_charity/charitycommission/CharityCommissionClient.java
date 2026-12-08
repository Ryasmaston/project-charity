package com.example.project_charity.charitycommission;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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

    private static final Logger log = LoggerFactory.getLogger(CharityCommissionClient.class);

    static final String KEY_HEADER = "Ocp-Apim-Subscription-Key";
    private static final int MAIN_CHARITY = 0;

    private final RestClient restClient;

    public CharityCommissionClient(
            @Value("${charity-commission.base-url}") String baseUrl,
            @Value("${charity-commission.api-key}") String apiKey) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                .defaultHeader(KEY_HEADER, apiKey)
                .requestFactory(new BufferingClientHttpRequestFactory(new SimpleClientHttpRequestFactory()))
                .requestInterceptor((request, body, execution) -> {
                    ClientHttpResponse response = execution.execute(request, body);
                    logResponse(request.getURI().getPath(), response);
                    return response;
                })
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

    /** Summary of the charity's latest annual return, including its activities text. */
    @Cacheable("charityOverview")
    public Optional<CharityOverviewResponse> getOverview(long registeredNumber) {
        return lookup(() -> restClient.get()
                .uri("/charityoverview/{number}/{suffix}", registeredNumber, MAIN_CHARITY)
                .retrieve()
                .body(CharityOverviewResponse.class));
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

    /** At DEBUG, logs each raw API response (path, status, body). Never logs the subscription key. */
    private static void logResponse(String path, ClientHttpResponse response) throws IOException {
        if (log.isDebugEnabled()) {
            String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
            log.debug("Charity Commission {} -> {}: {}", path, response.getStatusCode().value(), body);
        }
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

    /** checkprimarygrants answers {"primary_purpose_grant_making": true|false}; a bare boolean is accepted too. */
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
