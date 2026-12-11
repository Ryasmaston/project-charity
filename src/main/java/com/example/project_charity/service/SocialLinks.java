package com.example.project_charity.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Checks and tidies the social media links shown on a charity page. */
public final class SocialLinks {

    private SocialLinks() {}

    // facebook.com/<page>, with or without the scheme, www. or m., and a trailing slash or query
    private static final Pattern FACEBOOK_PAGE = Pattern.compile(
            "^(?:https?://)?(?:www\\.|m\\.|en-gb\\.)?facebook\\.com/([A-Za-z0-9.\\-]+)/?(?:[?#].*)?$",
            Pattern.CASE_INSENSITIVE);

    // facebook.com paths that aren't a page: share buttons, the like plugin, tracking pixels and so on
    static final Set<String> NOT_A_PAGE = Set.of(
            "dialog", "sharer", "sharer.php", "share", "share.php", "plugins", "tr", "login", "login.php",
            "groups", "events", "hashtag", "watch", "profile.php", "pages", "help", "policies", "privacy", "home.php");

    private static final Pattern CURATOR_FEED_ID = Pattern.compile("^[A-Za-z0-9\\-]{1,64}$");

    /** "facebook.com/OxfamGB/" → "https://www.facebook.com/OxfamGB"; empty if it isn't a Facebook page link. */
    public static Optional<String> normaliseFacebookUrl(String url) {
        if (url == null) {
            return Optional.empty();
        }
        Matcher m = FACEBOOK_PAGE.matcher(url.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        String page = m.group(1);
        if (NOT_A_PAGE.contains(page.toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of("https://www.facebook.com/" + page);
    }

    public static boolean isValidCuratorFeedId(String feedId) {
        return feedId != null && CURATOR_FEED_ID.matcher(feedId).matches();
    }

    /**
     * Facebook's Page Plugin: an iframe showing the page's latest posts, no API key needed.
     * Uses show_posts=true, though Facebook's docs call it deprecated: tabs=timeline shows visitors who aren't logged
     * in to Facebook only the page name and Follow button, and adding tabs alongside show_posts hides the posts again.
     */
    public static String facebookPluginUrl(String pageUrl) {
        return "https://www.facebook.com/plugins/page.php?href=" + URLEncoder.encode(pageUrl, StandardCharsets.UTF_8)
                + "&show_posts=true&width=500&height=600&small_header=true&adapt_container_width=true"
                + "&hide_cover=false&show_facepile=false";
    }
}
