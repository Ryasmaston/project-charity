package com.example.project_charity.charitycommission;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs CharityCommissionClient against an in-process fake of the Register API. */
class CharityCommissionClientTest {

    record Recorded(String path, String apiKey) {}
    record Reply(int status, String body) {}

    private HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private final Map<String, Reply> replies = new ConcurrentHashMap<>();
    private CharityCommissionClient client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        client = new CharityCommissionClient(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/register/api/", "test-key");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        requests.add(new Recorded(path, exchange.getRequestHeaders().getFirst(CharityCommissionClient.KEY_HEADER)));
        Reply reply = replies.getOrDefault(path, new Reply(404, ""));
        byte[] out = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(reply.status(), out.length == 0 ? -1 : out.length);
        if (out.length > 0) {
            exchange.getResponseBody().write(out);
        }
        exchange.close();
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = CharityCommissionClientTest.class.getResourceAsStream("/charitycommission/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void sendsSubscriptionKeyAndAsksForMainCharity() throws IOException {
        replies.put("/register/api/allcharitydetailsV2/202918/0", new Reply(200, fixture("allcharitydetailsV2.json")));

        client.getCharityDetails(202918);

        assertThat(requests).containsExactly(new Recorded("/register/api/allcharitydetailsV2/202918/0", "test-key"));
    }

    @Test
    void mapsCharityDetails() throws IOException {
        replies.put("/register/api/allcharitydetailsV2/202918/0", new Reply(200, fixture("allcharitydetailsV2.json")));

        CharityDetailsResponse details = client.getCharityDetails(202918).orElseThrow();

        assertThat(details.registeredNumber()).isEqualTo(202918L);
        assertThat(details.name()).isEqualTo("OXFAM");
        assertThat(details.registrationStatus()).isEqualTo("R");
        assertThat(details.activities()).startsWith("Working with others");
        assertThat(details.classifications()).hasSize(4)
                .first().isEqualTo(new Classification("What", "105", "The Prevention Or Relief Of Poverty"));
    }

    @Test
    void unknownCharityIsEmpty() {
        assertThat(client.getCharityDetails(99999999)).isEmpty();
    }

    @Test
    void emptyBodyIsEmpty() {
        replies.put("/register/api/allcharitydetailsV2/1/0", new Reply(200, "{}"));

        assertThat(client.getCharityDetails(1)).isEmpty();
    }

    @Test
    void mapsContactInformation() throws IOException {
        replies.put("/register/api/charitycontactinformation/202918/0",
                new Reply(200, fixture("charitycontactinformation.json")));

        CharityContactResponse contact = client.getContactInformation(202918).orElseThrow();

        assertThat(contact.addressLine1()).isEqualTo("Oxfam House");
        assertThat(contact.postcode()).isEqualTo("OX4 2JY");
        assertThat(contact.phone()).isEqualTo("0300 200 1300");
        assertThat(contact.email()).isEqualTo("enquiries@oxfam.org.uk");
        assertThat(contact.website()).isEqualTo("www.oxfam.org.uk");
    }

    @Test
    void readsPrimaryGrantsAsBareBooleanOrObject() {
        replies.put("/register/api/checkprimarygrants/1/0", new Reply(200, "true"));
        replies.put("/register/api/checkprimarygrants/2/0", new Reply(200, "{\"is_primary_grant_maker\": true}"));
        replies.put("/register/api/checkprimarygrants/3/0", new Reply(200, "false"));

        assertThat(client.isPrimarilyGrantMaking(1)).isTrue();
        assertThat(client.isPrimarilyGrantMaking(2)).isTrue();
        assertThat(client.isPrimarilyGrantMaking(3)).isFalse();
        assertThat(client.isPrimarilyGrantMaking(4)).isFalse();
    }

    @Test
    void searchesByEncodedName() throws IOException {
        replies.put("/register/api/searchCharityName/save%20the%20children",
                new Reply(200, fixture("searchCharityName.json")));

        List<CharitySearchResult> results = client.searchByName("save the children");

        assertThat(results).hasSize(3)
                .first().isEqualTo(new CharitySearchResult(202918L, 0, "OXFAM", "R"));
    }

    @Test
    void serverErrorsBecomeUnavailable() {
        replies.put("/register/api/allcharitydetailsV2/1/0", new Reply(500, "{\"message\":\"boom\"}"));

        assertThatThrownBy(() -> client.getCharityDetails(1))
                .isInstanceOf(CharityCommissionUnavailableException.class);
    }

    @Test
    void badKeyBecomesUnavailable() {
        replies.put("/register/api/allcharitydetailsV2/1/0", new Reply(401, "{\"message\":\"Access denied\"}"));

        assertThatThrownBy(() -> client.getCharityDetails(1))
                .isInstanceOf(CharityCommissionUnavailableException.class);
    }
}
