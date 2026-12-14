package com.example.project_charity.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * Fetches a page or file from a charity's website safely: short timeouts, a size cap, and redirects followed by
 * hand so every hop is checked to be on the public internet. Shared by FacebookPageFinder and CharityLogoFinder.
 */
class SafeWebFetcher {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final int MAX_REDIRECTS = 5;

    /** A 200 response: the address it finally came from (after redirects), its content type and its body. */
    record Fetched(URI uri, String contentType, byte[] body) {
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            // Redirects are followed by hand, so each hop's address is checked
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /** At most maxBytes of the body; empty for anything but a 200 from a public address. */
    Optional<Fetched> get(URI uri, String accept, int maxBytes) throws IOException, InterruptedException {
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!isPublicWebAddress(uri)) {
                return Optional.empty();
            }
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(TIMEOUT)
                    .header("User-Agent", "Mozilla/5.0 (compatible; ProjectCharity/1.0)")
                    .header("Accept", accept)
                    .GET().build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                response.body().close();
                Optional<String> location = response.headers().firstValue("Location");
                if (location.isEmpty()) {
                    return Optional.empty();
                }
                uri = uri.resolve(location.get());
                continue;
            }
            try (InputStream body = response.body()) {
                if (status != 200) {
                    return Optional.empty();
                }
                return Optional.of(new Fetched(uri, response.headers().firstValue("Content-Type").orElse(null),
                        body.readNBytes(maxBytes)));
            }
        }
        return Optional.empty();
    }

    /** Only http(s) to addresses on the public internet: never this server, its network or cloud metadata. */
    static boolean isPublicWebAddress(URI uri) {
        String scheme = uri.getScheme();
        if (uri.getHost() == null || scheme == null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return false;
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                        || address.isAnyLocalAddress() || address.isMulticastAddress()) {
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
