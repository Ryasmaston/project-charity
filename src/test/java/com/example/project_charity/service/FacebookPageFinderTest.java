package com.example.project_charity.service;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class FacebookPageFinderTest {

    @Test
    void findsTheFacebookPageAHomepageLinksTo() {
        String html = """
                <a href="https://www.facebook.com/sharer.php?u=https://www.oxfam.org.uk">Share</a>
                <a href="https://www.facebook.com/dialog/feed?app_id=1">Post</a>
                <img src="https://www.facebook.com/tr?id=123&ev=PageView">
                <footer>
                  <a href="https://www.facebook.com/oxfamGB/">Facebook</a>
                  <a href="https://twitter.com/oxfamgb">X</a>
                </footer>
                <script>{"sameAs":["https://www.facebook.com/oxfamgb/"]}</script>
                """;

        assertThat(FacebookPageFinder.extract(html)).contains("https://www.facebook.com/oxfamgb");
    }

    @Test
    void picksThePageLinkedMostOften() {
        String html = """
                <a href="//facebook.com/someoneelse">a partner</a>
                <a href="https://www.facebook.com/ourcharity">Facebook</a>
                <a href="https://m.facebook.com/ourcharity/">Facebook (mobile)</a>
                """;

        assertThat(FacebookPageFinder.extract(html)).contains("https://www.facebook.com/ourcharity");
    }

    @Test
    void findsNothingWithoutAFacebookPage() {
        assertThat(FacebookPageFinder.extract("<a href=\"https://www.facebook.com/sharer.php\">Share</a>")).isEmpty();
        assertThat(FacebookPageFinder.extract("<p>No social media here</p>")).isEmpty();
    }

    @Test
    void neverFetchesFromThisServerOrItsNetwork() {
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://localhost:8080/"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://127.0.0.1/"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://10.0.0.5/"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://192.168.1.1/"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://169.254.169.254/latest/meta-data"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("file:///etc/passwd"))).isFalse();
        assertThat(FacebookPageFinder.isPublicWebAddress(URI.create("http://8.8.8.8/"))).isTrue();
    }

    @Test
    void findsNothingForAMissingOrBadWebsite() {
        FacebookPageFinder finder = new FacebookPageFinder();
        assertThat(finder.find(null)).isEmpty();
        assertThat(finder.find(" ")).isEmpty();
        assertThat(finder.find("not a url at all")).isEmpty();
        assertThat(finder.find("http://localhost:1/")).isEmpty();
    }
}
