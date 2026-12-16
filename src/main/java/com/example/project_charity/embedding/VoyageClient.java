package com.example.project_charity.embedding;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;

/**
 * Embeds a user's paragraph with Voyage (the experimental pie generator). Charities' own vectors are made offline by
 * scripts/embeddings/embed_charities.py with the same model and dimensions; only queries are embedded here.
 */
@Component
public class VoyageClient {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;
    private final int dimensions;

    record EmbeddingRequest(List<String> input, String model,
                            @JsonProperty("input_type") String inputType,
                            @JsonProperty("output_dimension") int outputDimension) {}

    record EmbeddingResponse(List<Item> data) {
        record Item(List<Float> embedding) {}
    }

    public VoyageClient(@Value("${voyage.base-url}") String baseUrl,
                        @Value("${voyage.api-key:}") String apiKey,
                        @Value("${voyage.model}") String model,
                        @Value("${voyage.dimensions}") int dimensions) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.apiKey = apiKey;
        this.model = model;
        this.dimensions = dimensions;
    }

    public boolean configured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String model() {
        return model;
    }

    /** The paragraph as a query vector; throws EmbeddingUnavailableException if Voyage can't be reached or refuses. */
    public float[] embedQuery(String text) {
        if (!configured()) {
            throw new EmbeddingUnavailableException("No Voyage API key is set");
        }
        EmbeddingResponse response;
        try {
            response = restClient.post()
                    .uri("/embeddings")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new EmbeddingRequest(List.of(text), model, "query", dimensions))
                    .retrieve()
                    .body(EmbeddingResponse.class);
        } catch (RestClientException e) {
            throw new EmbeddingUnavailableException("Voyage embedding failed: " + e.getMessage(), e);
        }
        if (response == null || response.data() == null || response.data().isEmpty()
                || response.data().getFirst().embedding() == null
                || response.data().getFirst().embedding().size() != dimensions) {
            throw new EmbeddingUnavailableException("Voyage returned no embedding of " + dimensions + " dimensions");
        }
        List<Float> values = response.data().getFirst().embedding();
        float[] vector = new float[values.size()];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = values.get(i);
        }
        return vector;
    }
}
