package com.example.project_charity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds a charity's Facebook page from the website on its register entry, so its posts can be shown on the charity
 * page even when the charity has no account here. Reads the homepage and picks the facebook.com page it links to
 * most. Cached (the "facebookPage" cache), so each website is fetched at most once per cache period.
 */
@Service
public class FacebookPageFinder {

    private static final Logger log = LoggerFactory.getLogger(FacebookPageFinder.class);

    private static final int MAX_BYTES = 1_000_000;

    private static final Pattern FACEBOOK_LINK = Pattern.compile(
            "(?:https?:)?//(?:www\\.|m\\.|en-gb\\.)?facebook\\.com/[A-Za-z0-9.\\-]+", Pattern.CASE_INSENSITIVE);

    private final SafeWebFetcher fetcher = new SafeWebFetcher();

    @Cacheable("facebookPage")
    public Optional<String> find(String website) {
        if (website == null || website.isBlank()) {
            return Optional.empty();
        }
        try {
            return fetchHomepage(URI.create(website.trim())).flatMap(FacebookPageFinder::extract);
        } catch (IllegalArgumentException | IOException e) {
            log.debug("Couldn't read {} to look for a Facebook page: {}", website, e.toString());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** The Facebook page a homepage links to most; share buttons and the like are ignored. */
    static Optional<String> extract(String html) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Matcher m = FACEBOOK_LINK.matcher(html);
        while (m.find()) {
            String link = m.group();
            SocialLinks.normaliseFacebookUrl(link.startsWith("//") ? "https:" + link : link)
                    // Page names aren't case-sensitive: oxfamGB and oxfamgb are the same page
                    .ifPresent(url -> counts.merge(url.toLowerCase(Locale.ROOT), 1, Integer::sum));
        }
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }

    private Optional<String> fetchHomepage(URI uri) throws IOException, InterruptedException {
        return fetcher.get(uri, "text/html", MAX_BYTES)
                .map(page -> new String(page.body(), StandardCharsets.UTF_8));
    }

    /** Only http(s) to addresses on the public internet: never this server, its network or cloud metadata. */
    static boolean isPublicWebAddress(URI uri) {
        return SafeWebFetcher.isPublicWebAddress(uri);
    }
}
