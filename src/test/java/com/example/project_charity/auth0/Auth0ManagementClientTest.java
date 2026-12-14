package com.example.project_charity.auth0;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exercises Auth0ManagementClient against a tiny in-process fake of the Auth0 API,
 * so real HTTP requests are made without touching Auth0.
 */
class Auth0ManagementClientTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Recorded(String method, String path, String query, String authorization, Map<String, Object> body) {}

    private HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private volatile int tokenExpiresIn = 86400;
    private volatile int userApiStatus = 200;
    private Auth0ManagementClient client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        client = new Auth0ManagementClient(issuer, "test-client-id", "test-client-secret", "Test-Connection");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @SuppressWarnings("unchecked")
    private void handle(HttpExchange exchange) throws IOException {
        byte[] raw = exchange.getRequestBody().readAllBytes();
        Map<String, Object> body = raw.length == 0 ? Map.of() : JSON.readValue(raw, Map.class);
        String path = exchange.getRequestURI().getRawPath();
        requests.add(new Recorded(
                exchange.getRequestMethod(),
                path,
                exchange.getRequestURI().getQuery(),
                exchange.getRequestHeaders().getFirst("Authorization"),
                body));

        int status;
        Object response;
        if (path.equals("/oauth/token")) {
            status = 200;
            long tokenCount = requests.stream().filter(r -> r.path().equals("/oauth/token")).count();
            response = Map.of("access_token", "token-" + tokenCount, "expires_in", tokenExpiresIn);
        } else if (exchange.getRequestMethod().equals("DELETE")) {
            status = userApiStatus == 200 ? 204 : userApiStatus;
            response = null;
        } else if (path.equals("/api/v2/users") && exchange.getRequestMethod().equals("GET")) {
            status = userApiStatus;
            response = List.of(Map.of("user_id", "auth0|1", "email", "a@example.com"));
        } else if (path.startsWith("/api/v2/users/") && exchange.getRequestMethod().equals("GET")) {
            status = userApiStatus;
            response = Map.of("email", "current@example.com");
        } else {
            status = userApiStatus;
            response = Map.of("user_id", "auth0|1", "echo", body);
        }

        if (response == null) {
            exchange.sendResponseHeaders(status, -1);
        } else {
            byte[] out = JSON.writeValueAsString(response).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
        }
        exchange.close();
    }

    private List<Recorded> apiRequests() {
        return requests.stream().filter(r -> !r.path().equals("/oauth/token")).toList();
    }

    private long tokenRequests() {
        return requests.stream().filter(r -> r.path().equals("/oauth/token")).count();
    }

    @Test
    void fetchesTokenWithClientCredentials() {
        client.listUsers();

        Recorded tokenRequest = requests.getFirst();
        assertThat(tokenRequest.method()).isEqualTo("POST");
        assertThat(tokenRequest.path()).isEqualTo("/oauth/token");
        assertThat(tokenRequest.body())
                .containsEntry("grant_type", "client_credentials")
                .containsEntry("client_id", "test-client-id")
                .containsEntry("client_secret", "test-client-secret")
                .containsEntry("audience", "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v2/");
    }

    @Test
    void cachesTokenBetweenCalls() {
        client.listUsers();
        client.listUsers();
        client.deleteUser("auth0|1");

        assertThat(tokenRequests()).isEqualTo(1);
        assertThat(apiRequests()).allSatisfy(r -> assertThat(r.authorization()).isEqualTo("Bearer token-1"));
    }

    @Test
    void refetchesTokenWhenExpired() {
        // expires_in below the 60s safety margin means the token is already considered expired
        tokenExpiresIn = 30;

        client.listUsers();
        client.listUsers();

        assertThat(tokenRequests()).isEqualTo(2);
        assertThat(apiRequests().get(1).authorization()).isEqualTo("Bearer token-2");
    }

    @Test
    void issuerWithoutTrailingSlashIsHandled() {
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        new Auth0ManagementClient(issuer, "id", "secret", "conn").listUsers();

        assertThat(apiRequests().getFirst().path()).isEqualTo("/api/v2/users");
    }

    @Test
    void createUserPostsEmailPasswordAndConnection() {
        Map<String, Object> result = client.createUser("new@example.com", "Pa55word!");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("POST");
        assertThat(r.path()).isEqualTo("/api/v2/users");
        assertThat(r.body())
                .containsEntry("email", "new@example.com")
                .containsEntry("password", "Pa55word!")
                .containsEntry("connection", "Test-Connection");
        assertThat(result).containsEntry("user_id", "auth0|1");
    }

    @Test
    void listUsersRequestsSelectedFields() {
        List<Map<String, Object>> users = client.listUsers();

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("GET");
        assertThat(r.query()).contains("per_page=50", "fields=user_id,email,name,created_at", "include_fields=true");
        assertThat(users).hasSize(1);
        assertThat(users.getFirst()).containsEntry("email", "a@example.com");
    }

    @Test
    void updateUsernamePatchesNameAndConnection() {
        client.updateUsername("auth0|abc", "newname");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("PATCH");
        assertThat(r.path()).isEqualTo("/api/v2/users/auth0%7Cabc");
        assertThat(r.body()).containsOnly(
                Map.entry("name", "newname"),
                Map.entry("connection", "Test-Connection"));
    }

    @Test
    void updateEmailPatchesEmailAndRequestsVerification() {
        client.updateEmail("auth0|abc", "changed@example.com");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("PATCH");
        assertThat(r.body()).containsOnly(
                Map.entry("email", "changed@example.com"),
                Map.entry("verify_email", true),
                Map.entry("connection", "Test-Connection"));
    }

    @Test
    void getEmailReadsTheUsersEmailField() {
        String email = client.getEmail("auth0|abc");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("GET");
        assertThat(r.path()).isEqualTo("/api/v2/users/auth0%7Cabc");
        assertThat(r.query()).contains("fields=email", "include_fields=true");
        assertThat(email).isEqualTo("current@example.com");
    }

    @Test
    void updatePasswordPatchesPassword() {
        client.updatePassword("auth0|abc", "N3wPass!");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("PATCH");
        assertThat(r.body()).containsOnly(
                Map.entry("password", "N3wPass!"),
                Map.entry("connection", "Test-Connection"));
    }

    @Test
    void deleteUserSendsDeleteToEncodedUserPath() {
        client.deleteUser("auth0|abc");

        Recorded r = apiRequests().getFirst();
        assertThat(r.method()).isEqualTo("DELETE");
        assertThat(r.path()).isEqualTo("/api/v2/users/auth0%7Cabc");
        assertThat(r.authorization()).isEqualTo("Bearer token-1");
    }

    @Test
    void errorResponsesFromAuth0Propagate() {
        userApiStatus = 409;

        assertThatThrownBy(() -> client.createUser("dupe@example.com", "pw"))
                .isInstanceOf(HttpClientErrorException.Conflict.class);
    }
}
