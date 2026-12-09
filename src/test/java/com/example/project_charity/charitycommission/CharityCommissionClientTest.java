package com.example.project_charity.charitycommission;

import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import com.example.project_charity.charitycommission.RegisterResponses.FinancialYearResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GoverningDocumentResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GovernanceResponse;
import com.example.project_charity.charitycommission.RegisterResponses.OtherRegulatorResponse;
import com.example.project_charity.charitycommission.RegisterResponses.PolicyResponse;
import com.example.project_charity.charitycommission.RegisterResponses.RegulatoryReportResponse;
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
        assertThat(details.addressLine2()).isEqualTo("2600 John Smith Drive");
        assertThat(details.postcode()).isEqualTo("OX4 2JY");
        assertThat(details.phone()).isEqualTo("08703332444");
        assertThat(details.email()).isEqualTo("heretohelp@oxfam.org.uk");
        assertThat(details.website()).isEqualTo("www.oxfam.org.uk");
        assertThat(details.classifications()).hasSize(14)
                .first().isEqualTo(new Classification("What", "105", "The Prevention Or Relief Of Poverty"));
        assertThat(details.dateOfRegistration()).startsWith("1965-09-07");
        assertThat(details.reportingStatus()).isEqualTo("Submission Received");
        assertThat(details.insolvent()).isFalse();
        assertThat(details.latestYearEnd()).startsWith("2025-03-31");
        assertThat(details.latestIncome()).isEqualTo(339_366_903L);
        assertThat(details.latestExpenditure()).isEqualTo(362_636_196L);
        assertThat(details.countries()).hasSize(3)
                .first().isEqualTo(new CharityDetailsResponse.Country("Afghanistan", "Asia"));
        assertThat(details.otherNames()).containsExactly(new CharityDetailsResponse.OtherName("OXFAM GB", "W"));
        assertThat(details.trustees()).isEmpty();
        assertThat(details.regions()).isEmpty();
        assertThat(details.localAuthorities()).isEmpty();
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
    void mapsOverviewActivities() throws IOException {
        replies.put("/register/api/charityoverview/202918/0", new Reply(200, fixture("charityoverview.json")));

        assertThat(client.getOverview(202918).orElseThrow().activities())
                .startsWith("Oxfam's objects are to prevent and relieve poverty");
    }

    @Test
    void mapsOverviewPeopleAndPayBands() throws IOException {
        replies.put("/register/api/charityoverview/202918/0", new Reply(200, fixture("charityoverview.json")));
        replies.put("/register/api/charityoverview/1/0", new Reply(200,
                "{\"exp_charitable_activities\": 300.0, \"band_60001_70000\": 50, \"band_over_500000\": null}"));

        CharityOverviewResponse oxfam = client.getOverview(202918).orElseThrow();
        assertThat(oxfam.employees()).isEqualTo(4084L);
        assertThat(oxfam.volunteers()).isEqualTo(28920L);
        assertThat(oxfam.trustees()).isEqualTo(10L);

        CharityOverviewResponse other = client.getOverview(1).orElseThrow();
        assertThat(other.spendingCharitableActivities()).isEqualTo(300L);
        assertThat(other.otherFields()).containsEntry("band_60001_70000", 50);
    }

    @Test
    void singleRecordEndpointsAcceptObjectOrOneItemList() {
        replies.put("/register/api/charityoverview/1/0", new Reply(200, "{\"activities\": \"An object.\"}"));
        replies.put("/register/api/charityoverview/2/0", new Reply(200, "[{\"activities\": \"In a list.\"}]"));
        replies.put("/register/api/charityoverview/3/0", new Reply(200, "[]"));

        assertThat(client.getOverview(1)).map(CharityOverviewResponse::activities).contains("An object.");
        assertThat(client.getOverview(2)).map(CharityOverviewResponse::activities).contains("In a list.");
        assertThat(client.getOverview(3)).isEmpty();
        assertThat(client.getOverview(4)).isEmpty();
    }

    @Test
    void listEndpointsAcceptListOrLoneObject() throws IOException {
        replies.put("/register/api/charityfinancialhistory/202918/0",
                new Reply(200, fixture("charityfinancialhistory.json")));
        replies.put("/register/api/charitypolicyinformation/202918/0",
                new Reply(200, "{\"policy_desc\": \"Safeguarding vulnerable beneficiaries\"}"));

        assertThat(client.getFinancialHistory(202918)).hasSize(2)
                .first().isEqualTo(new FinancialYearResponse("2025-03-31T00:00:00", 339_366_903L, 362_636_196L));
        assertThat(client.getPolicies(202918))
                .containsExactly(new PolicyResponse("Safeguarding vulnerable beneficiaries"));
        assertThat(client.getRegulatoryReports(202918)).isEmpty();
    }

    @Test
    void mapsGovernanceDocumentAndRegulators() {
        replies.put("/register/api/charitygovernanceinformation/1/0", new Reply(200, "{\"gift_aid\": true, \"has_land\": false}"));
        replies.put("/register/api/charitygoverningdocument/1/0",
                new Reply(200, "{\"charitable_objects\": \"To relieve poverty.\", \"area_of_benefit\": \"Worldwide\"}"));
        replies.put("/register/api/CharityOtherRegulators/1/0",
                new Reply(200, "[{\"regulator_desc\": \"Ofsted\", \"regulator_web\": \"www.ofsted.gov.uk\"}]"));
        replies.put("/register/api/charityregulatoryreport/1/0",
                new Reply(200, "[{\"report_name\": \"Official warning\", \"report_location\": null, \"date_published\": \"2023-01-05T00:00:00\"}]"));

        assertThat(client.getGovernance(1)).contains(new GovernanceResponse(true));
        assertThat(client.getGoverningDocument(1)).contains(new GoverningDocumentResponse("To relieve poverty.", "Worldwide"));
        assertThat(client.getOtherRegulators(1)).containsExactly(new OtherRegulatorResponse("Ofsted", "www.ofsted.gov.uk"));
        assertThat(client.getRegulatoryReports(1))
                .containsExactly(new RegulatoryReportResponse("Official warning", null, "2023-01-05T00:00:00"));
    }

    @Test
    void readsPrimaryGrantsAsBareBooleanOrObject() throws IOException {
        replies.put("/register/api/checkprimarygrants/1/0", new Reply(200, "true"));
        replies.put("/register/api/checkprimarygrants/2/0", new Reply(200, fixture("checkprimarygrants.json")));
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
