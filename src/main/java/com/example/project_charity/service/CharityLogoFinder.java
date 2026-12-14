package com.example.project_charity.service;

import com.example.project_charity.model.CharityLogo.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds a charity's logo from its website: the icon its homepage declares (apple-touch-icon, then icon, preferring
 * the largest and PNG), else /favicon.ico. Fetches through SafeWebFetcher, like FacebookPageFinder. Only PNG, JPEG,
 * ICO and WebP up to 200 KB are kept, checked by content type and first bytes; never SVG, which can hold scripts.
 */
@Service
public class CharityLogoFinder {

    private static final Logger log = LoggerFactory.getLogger(CharityLogoFinder.class);

    static final int MAX_IMAGE_BYTES = 200 * 1024;
    /** Smaller icons look blurry in the circle; checked where the file header gives the size (PNG, ICO). */
    static final int MIN_PIXELS = 48;
    private static final int MAX_PAGE_BYTES = 1_000_000;

    /** image and contentType are set only when FOUND. */
    public record Result(Status status, byte[] image, String contentType) {
        static Result of(Status status) {
            return new Result(status, null, null);
        }
    }

    private static final Pattern LINK_TAG = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    private static final Pattern SIZE = Pattern.compile("(\\d+)x(\\d+)", Pattern.CASE_INSENSITIVE);

    /** The content types accepted, and the one stored for each. */
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "image/png", "image/png",
            "image/jpeg", "image/jpeg",
            "image/jpg", "image/jpeg",
            "image/x-icon", "image/x-icon",
            "image/vnd.microsoft.icon", "image/x-icon",
            "image/webp", "image/webp");

    private final SafeWebFetcher fetcher = new SafeWebFetcher();

    public Result find(String website) {
        if (website == null || website.isBlank()) {
            return Result.of(Status.NONE);
        }
        try {
            URI home = URI.create(website.trim());
            if (!SafeWebFetcher.isPublicWebAddress(home)) {
                return Result.of(Status.NONE);
            }
            Optional<SafeWebFetcher.Fetched> page = fetcher.get(home, "text/html", MAX_PAGE_BYTES);
            if (page.isEmpty()) {
                return Result.of(Status.FAILED);
            }
            String html = new String(page.get().body(), StandardCharsets.UTF_8);
            for (URI link : iconLinks(html, page.get().uri())) {
                Optional<Result> logo = download(link);
                if (logo.isPresent()) {
                    return logo.get();
                }
            }
            return Result.of(Status.NONE);
        } catch (IllegalArgumentException | IOException e) {
            log.debug("Couldn't read {} to look for a logo: {}", website, e.toString());
            return Result.of(Status.FAILED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.of(Status.FAILED);
        }
    }

    private Optional<Result> download(URI link) throws InterruptedException {
        try {
            // One byte over the limit, so a bigger file is rejected rather than cut short
            return fetcher.get(link, "image/*", MAX_IMAGE_BYTES + 1)
                    .flatMap(image -> imageType(image.contentType(), image.body())
                            .map(type -> new Result(Status.FOUND, image.body(), type)));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * The icons a homepage declares, best first, then /favicon.ico. Relative links are resolved against the page's
     * address; data: and SVG links are left out, and og:image isn't used (usually a banner, not a logo).
     */
    static List<URI> iconLinks(String html, URI page) {
        List<Icon> icons = new ArrayList<>();
        Matcher tags = LINK_TAG.matcher(html);
        while (tags.find()) {
            Icon icon = icon(tags.group(), page);
            if (icon != null) {
                icons.add(icon);
            }
        }
        // Stable sort, so equally good icons keep the page's order
        icons.sort(Comparator.comparingInt(Icon::kind)
                .thenComparing(Comparator.comparingInt(Icon::size).reversed())
                .thenComparing(icon -> !icon.png()));
        LinkedHashSet<URI> links = new LinkedHashSet<>();
        icons.forEach(icon -> links.add(icon.uri()));
        links.add(page.resolve("/favicon.ico"));
        return List.copyOf(links);
    }

    /** kind 0 is apple-touch-icon, 1 is icon or shortcut icon; size is the largest of its sizes, 0 if none given. */
    private record Icon(URI uri, int kind, int size, boolean png) {
    }

    private static Icon icon(String tag, URI page) {
        Map<String, String> attributes = new HashMap<>();
        Matcher m = ATTRIBUTE.matcher(tag);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            attributes.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT), value.trim().replace("&amp;", "&"));
        }
        String rel = attributes.getOrDefault("rel", "").toLowerCase(Locale.ROOT);
        String href = attributes.get("href");
        String type = attributes.getOrDefault("type", "").toLowerCase(Locale.ROOT);
        int kind = rel.contains("apple-touch-icon") ? 0 : List.of(rel.split("\\s+")).contains("icon") ? 1 : -1;
        if (kind < 0 || href == null || href.isEmpty() || href.toLowerCase(Locale.ROOT).startsWith("data:")
                || type.contains("svg") || href.toLowerCase(Locale.ROOT).split("[?#]")[0].endsWith(".svg")) {
            return null;
        }
        URI uri;
        try {
            uri = page.resolve(href);
        } catch (IllegalArgumentException e) {
            return null;
        }
        int size = 0;
        Matcher sizes = SIZE.matcher(attributes.getOrDefault("sizes", ""));
        while (sizes.find()) {
            size = Math.max(size, Math.min(Integer.parseInt(sizes.group(1)), Integer.parseInt(sizes.group(2))));
        }
        boolean png = type.equals("image/png") || uri.getPath() != null
                && uri.getPath().toLowerCase(Locale.ROOT).endsWith(".png");
        return new Icon(uri, kind, size, png);
    }

    /**
     * The content type to store, if this is really a PNG, JPEG, ICO or WebP of at most 200 KB: both the response's
     * content type and the file's first bytes must say so. PNGs and ICOs under 48px are refused too.
     */
    static Optional<String> imageType(String contentType, byte[] body) {
        if (contentType == null || body.length > MAX_IMAGE_BYTES) {
            return Optional.empty();
        }
        String type = CONTENT_TYPES.get(contentType.split(";")[0].trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            return Optional.empty();
        }
        boolean matches = switch (type) {
            case "image/png" -> startsWith(body, 0x89, 'P', 'N', 'G') && pngSize(body) >= MIN_PIXELS;
            case "image/jpeg" -> startsWith(body, 0xFF, 0xD8, 0xFF);
            case "image/x-icon" -> startsWith(body, 0, 0, 1, 0) && largestIcoEntry(body) >= MIN_PIXELS;
            default -> body.length >= 12 && startsWith(body, 'R', 'I', 'F', 'F')
                    && new String(body, 8, 4, StandardCharsets.ISO_8859_1).equals("WEBP");
        };
        return matches ? Optional.of(type) : Optional.empty();
    }

    private static boolean startsWith(byte[] body, int... prefix) {
        if (body.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((body[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /** The smaller side, from the IHDR chunk's width and height (bytes 16–23, big-endian); 0 if cut short. */
    private static int pngSize(byte[] body) {
        return body.length < 24 ? 0 : Math.min(bigEndianInt(body, 16), bigEndianInt(body, 20));
    }

    private static int bigEndianInt(byte[] b, int at) {
        return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | (b[at + 3] & 0xFF);
    }

    /** The largest image in an ICO's directory: 16-byte entries from byte 6, width then height; 0 means 256. */
    private static int largestIcoEntry(byte[] body) {
        if (body.length < 6) {
            return 0;
        }
        int count = (body[4] & 0xFF) | (body[5] & 0xFF) << 8;
        int largest = 0;
        for (int i = 0; i < count && 6 + 16 * i + 1 < body.length; i++) {
            int width = body[6 + 16 * i] & 0xFF;
            int height = body[7 + 16 * i] & 0xFF;
            largest = Math.max(largest, Math.min(width == 0 ? 256 : width, height == 0 ? 256 : height));
        }
        return largest;
    }
}
