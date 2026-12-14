package com.example.project_charity.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SocialLinksTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.facebook.com/oxfamGB", "https://www.facebook.com/oxfamGB/", "http://facebook.com/oxfamGB",
            "facebook.com/oxfamGB", "www.facebook.com/oxfamGB", "https://m.facebook.com/oxfamGB",
            " https://www.facebook.com/oxfamGB/?ref=footer "})
    void normalisesFacebookPageLinks(String url) {
        assertThat(SocialLinks.normaliseFacebookUrl(url)).contains("https://www.facebook.com/oxfamGB");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.facebook.com/sharer.php", "https://www.facebook.com/dialog/feed", "https://www.facebook.com/tr",
            "https://www.facebook.com/", "https://example.com/oxfamGB", "https://facebook.com.evil.example/oxfam",
            "javascript:alert(1)", ""})
    void rejectsLinksThatAreNotAFacebookPage(String url) {
        assertThat(SocialLinks.normaliseFacebookUrl(url)).isEmpty();
    }

    @Test
    void nullIsNotAFacebookPage() {
        assertThat(SocialLinks.normaliseFacebookUrl(null)).isEmpty();
    }

    @Test
    void checksCuratorFeedIds() {
        assertThat(SocialLinks.isValidCuratorFeedId("7d3b2a10-1c2e-4f5a-9b8c-0a1b2c3d4e5f")).isTrue();
        assertThat(SocialLinks.isValidCuratorFeedId("abc123")).isTrue();
        assertThat(SocialLinks.isValidCuratorFeedId("../evil")).isFalse();
        assertThat(SocialLinks.isValidCuratorFeedId("<script>")).isFalse();
        assertThat(SocialLinks.isValidCuratorFeedId("")).isFalse();
        assertThat(SocialLinks.isValidCuratorFeedId(null)).isFalse();
    }

    @Test
    void buildsThePagePluginUrl() {
        // show_posts, not tabs: with tabs=timeline, visitors not logged in to Facebook see no posts
        assertThat(SocialLinks.facebookPluginUrl("https://www.facebook.com/oxfamgb"))
                .startsWith("https://www.facebook.com/plugins/page.php?href=https%3A%2F%2Fwww.facebook.com%2Foxfamgb&show_posts=true")
                .doesNotContain("tabs=");
    }
}
