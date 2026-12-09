package com.example.project_charity.charitycommission;

import com.example.project_charity.charitycommission.RegisterResponses.FinancialYearResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GoverningDocumentResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GovernanceResponse;
import com.example.project_charity.charitycommission.RegisterResponses.OtherRegulatorResponse;
import com.example.project_charity.charitycommission.RegisterResponses.PolicyResponse;
import com.example.project_charity.charitycommission.RegisterResponses.RegulatoryReportResponse;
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
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
    private final JsonMapper mapper = JsonMapper.builder().build();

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
        return one("/allcharitydetailsV2/{number}/{suffix}", registeredNumber, CharityDetailsResponse.class)
                .filter(d -> d.name() != null);
    }

    /** The latest Annual Return: activities text, income and spending breakdown, staff and volunteers. */
    @Cacheable("charityOverview")
    public Optional<CharityOverviewResponse> getOverview(long registeredNumber) {
        return one("/charityoverview/{number}/{suffix}", registeredNumber, CharityOverviewResponse.class);
    }

    /** Income and spending for up to the last 5 financial years. */
    @Cacheable("charityHistory")
    public List<FinancialYearResponse> getFinancialHistory(long registeredNumber) {
        return many("/charityfinancialhistory/{number}/{suffix}", registeredNumber, FinancialYearResponse.class);
    }

    @Cacheable("charityPolicies")
    public List<PolicyResponse> getPolicies(long registeredNumber) {
        return many("/charitypolicyinformation/{number}/{suffix}", registeredNumber, PolicyResponse.class);
    }

    @Cacheable("charityGoverningDocument")
    public Optional<GoverningDocumentResponse> getGoverningDocument(long registeredNumber) {
        return one("/charitygoverningdocument/{number}/{suffix}", registeredNumber, GoverningDocumentResponse.class);
    }

    @Cacheable("charityGovernance")
    public Optional<GovernanceResponse> getGovernance(long registeredNumber) {
        return one("/charitygovernanceinformation/{number}/{suffix}", registeredNumber, GovernanceResponse.class);
    }

    @Cacheable("charityRegulatoryReports")
    public List<RegulatoryReportResponse> getRegulatoryReports(long registeredNumber) {
        return many("/charityregulatoryreport/{number}/{suffix}", registeredNumber, RegulatoryReportResponse.class);
    }

    @Cacheable("charityOtherRegulators")
    public List<OtherRegulatorResponse> getOtherRegulators(long registeredNumber) {
        return many("/CharityOtherRegulators/{number}/{suffix}", registeredNumber, OtherRegulatorResponse.class);
    }

    /** True when the Commission records the charity's primary purpose as grant making. */
    @Cacheable("charityGrants")
    public boolean isPrimarilyGrantMaking(long registeredNumber) {
        return fetch("/checkprimarygrants/{number}/{suffix}", registeredNumber)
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

    private Optional<JsonNode> fetch(String uri, long registeredNumber) {
        return lookup(() -> restClient.get()
                .uri(uri, registeredNumber, MAIN_CHARITY)
                .retrieve()
                .body(JsonNode.class));
    }

    /** The docs don't say whether single-record endpoints answer with an object or a one-item list; accept either. */
    private <T> Optional<T> one(String uri, long registeredNumber, Class<T> type) {
        return fetch(uri, registeredNumber)
                .map(node -> node.isArray() ? node.path(0) : node)
                .filter(JsonNode::isObject)
                .map(node -> convert(node, type));
    }

    /** List endpoints, accepting a lone object as a one-item list. */
    private <T> List<T> many(String uri, long registeredNumber, Class<T> type) {
        JsonNode node = fetch(uri, registeredNumber).orElse(null);
        List<T> items = new ArrayList<>();
        if (node == null) {
            return items;
        }
        if (node.isObject()) {
            items.add(convert(node, type));
        } else if (node.isArray()) {
            for (JsonNode child : node.values()) {
                if (child.isObject()) {
                    items.add(convert(child, type));
                }
            }
        }
        return items;
    }

    private <T> T convert(JsonNode node, Class<T> type) {
        try {
            return mapper.treeToValue(node, type);
        } catch (JacksonException e) {
            throw new CharityCommissionUnavailableException("Unexpected Charity Commission API response", e);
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
