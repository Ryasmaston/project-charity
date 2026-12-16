package com.example.project_charity.embedding;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs VoyageClient against an in-process fake of the embeddings endpoint; never calls Voyage. */
class VoyageClientTest {

    private HttpServer server;
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String reply;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/embeddings", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] out = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private VoyageClient client(String key) {
        return new VoyageClient("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/", key, "voyage-4-lite", 3);
    }

    @Test
    void embedsAQueryWithTheConfiguredModelAndDimensions() {
        reply = """
                {"object": "list", "data": [{"object": "embedding", "embedding": [0.1, -0.2, 0.3], "index": 0}],
                 "model": "voyage-4-lite", "usage": {"total_tokens": 9}}
                """;

        float[] vector = client("test-key").embedQuery("animal rescue");

        assertThat(vector).containsExactly(0.1f, -0.2f, 0.3f);
        assertThat(authorization.get()).isEqualTo("Bearer test-key");
        assertThat(requestBody.get())
                .contains("\"input\":[\"animal rescue\"]")
                .contains("\"model\":\"voyage-4-lite\"")
                .contains("\"input_type\":\"query\"")
                .contains("\"output_dimension\":3");
    }

    @Test
    void failsCleanlyOnAnErrorOrTheWrongSize() {
        status = 429;
        reply = "{\"detail\": \"rate limited\"}";
        assertThatThrownBy(() -> client("test-key").embedQuery("x")).isInstanceOf(EmbeddingUnavailableException.class);

        status = 200;
        reply = "{\"data\": [{\"embedding\": [0.1, 0.2]}]}";
        assertThatThrownBy(() -> client("test-key").embedQuery("x")).isInstanceOf(EmbeddingUnavailableException.class);
    }

    @Test
    void isNotConfiguredWithoutAKey() {
        assertThat(client("").configured()).isFalse();
        assertThatThrownBy(() -> client("").embedQuery("x")).isInstanceOf(EmbeddingUnavailableException.class);
    }
}
