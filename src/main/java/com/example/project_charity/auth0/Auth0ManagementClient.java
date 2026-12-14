package com.example.project_charity.auth0;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component
public class Auth0ManagementClient {

    private final RestClient restClient = RestClient.create();
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    private String cachedToken;
    private Instant tokenExpiry = Instant.EPOCH;
    private final String connection;

    public Auth0ManagementClient(
            @Value("${okta.oauth2.issuer}") String issuer,
            @Value("${okta.oauth2.client-id}") String clientId,
            @Value("${okta.oauth2.client-secret}") String clientSecret,
            @Value("${okta.oauth2.auth0.management.connection:Username-Password-Authentication}") String connection) {
        this.baseUrl = issuer.endsWith("/") ? issuer : issuer + "/";
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.connection = connection;
    }

    public Map<String, Object> createUser(String email, String password) {
        return restClient.post()
                .uri(baseUrl + "api/v2/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "email", email,
                        "password", password,
                        "connection", connection))
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    public List<Map<String, Object>> listUsers() {
        return restClient.get()
                .uri(baseUrl + "api/v2/users?per_page=50&fields=user_id,email,name,created_at&include_fields=true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .retrieve()
                .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    // The user's current email in Auth0 (the login token's copy goes stale after a change)
    public String getEmail(String auth0UserId) {
        Map<String, Object> user = restClient.get()
                .uri(baseUrl + "api/v2/users/{id}?fields=email&include_fields=true", auth0UserId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
        return user == null ? null : (String) user.get("email");
    }

    public Map<String, Object> updateUser(String auth0UserId, Map<String, Object> changes) {
        return restClient.patch()
                .uri(baseUrl + "api/v2/users/{id}", auth0UserId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .body(changes)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    public void updateUsername(String auth0Id, String username) {
        updateUser(auth0Id, Map.of(
                "name", username,
                "connection", connection
        ));
    }

    public void updateEmail(String auth0Id, String email) {
        updateUser(auth0Id, Map.of(
                "email", email,
                "verify_email", true,
                "connection", connection));
    }

    public void updatePassword(String auth0Id, String password) {
        updateUser(auth0Id, Map.of(
                "password", password,
                "connection", connection));
    }

    public void deleteUser(String auth0UserId) {
        restClient.delete()
                .uri(baseUrl + "api/v2/users/{id}", auth0UserId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .retrieve()
                .toBodilessEntity();
    }

    private synchronized String token() {
        if (cachedToken != null && Instant.now().isBefore(tokenExpiry)) {
            return cachedToken;
        }
        Map<?, ?> response = restClient.post()
                .uri(baseUrl + "oauth/token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "grant_type", "client_credentials",
                        "client_id", clientId,
                        "client_secret", clientSecret,
                        "audience", baseUrl + "api/v2/"))
                .retrieve()
                .body(Map.class);

        cachedToken = (String) response.get("access_token");
        tokenExpiry = Instant.now().plusSeconds(((Number) response.get("expires_in")).longValue() - 60);
        return cachedToken;
    }
}