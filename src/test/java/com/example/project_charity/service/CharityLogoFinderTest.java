package com.example.project_charity.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CharityLogoFinderTest {

    private static final URI PAGE = URI.create("https://example.org/charity/home");
    private static final String FAVICON = "https://example.org/favicon.ico";

    static Stream<Arguments> pages() {
        return Stream.of(
                Arguments.of("apple-touch-icon before icon",
                        "<link rel=\"icon\" href=\"/i.png\"><link rel=\"apple-touch-icon\" href=\"/a.png\">",
                        List.of("https://example.org/a.png", "https://example.org/i.png", FAVICON)),
                Arguments.of("largest sizes first",
                        "<link rel=\"icon\" sizes=\"16x16\" href=\"/s.png\"><LINK REL='icon' SIZES='192x192' HREF='/l.png'>",
                        List.of("https://example.org/l.png", "https://example.org/s.png", FAVICON)),
                Arguments.of("PNG before ICO",
                        "<link rel=\"shortcut icon\" href=\"/x.ico\"><link rel=\"icon\" type=\"image/png\" href=\"/y\">",
                        List.of("https://example.org/y", "https://example.org/x.ico", FAVICON)),
                Arguments.of("relative links resolved against the page",
                        "<link rel=\"icon\" href=\"img/logo.png\"><link rel=\"apple-touch-icon\" href=\"//cdn.example.net/t.png\">",
                        List.of("https://cdn.example.net/t.png", "https://example.org/charity/img/logo.png", FAVICON)),
                Arguments.of("SVG and data: ignored",
                        "<link rel=\"icon\" href=\"/logo.svg\"><link rel=\"icon\" type=\"image/svg+xml\" href=\"/logo2\">"
                                + "<link rel=\"icon\" href=\"data:image/png;base64,AAAA\">",
                        List.of(FAVICON)),
                Arguments.of("only /favicon.ico without icon links",
                        "<link rel=\"stylesheet\" href=\"/site.css\"><meta property=\"og:image\" content=\"/banner.png\">",
                        List.of(FAVICON)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pages")
    void picksIconsInOrder(String description, String html, List<String> expected) {
        assertThat(CharityLogoFinder.iconLinks(html, PAGE)).map(URI::toString).containsExactlyElementsOf(expected);
    }

    static Stream<Arguments> rejected() {
        byte[] oversized = Arrays.copyOf(png(64), CharityLogoFinder.MAX_IMAGE_BYTES + 1);
        return Stream.of(
                Arguments.of("over 200 KB", "image/png", oversized),
                Arguments.of("an HTML page labelled as a PNG", "image/png",
                        "<html><body>Not found</body></html>".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("PNG bytes not labelled as an image", "text/html", png(64)),
                Arguments.of("SVG", "image/svg+xml",
                        "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                                .getBytes(StandardCharsets.UTF_8)),
                Arguments.of("a PNG under 48px", "image/png", png(32)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejected")
    void rejectsOversizedOrFakeImages(String description, String contentType, byte[] body) {
        assertThat(CharityLogoFinder.imageType(contentType, body)).isEmpty();
    }

    static Stream<Arguments> accepted() {
        return Stream.of(
                Arguments.of("image/png", png(64), "image/png"),
                Arguments.of("image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, "image/jpeg"),
                Arguments.of("image/vnd.microsoft.icon", ico(16, 0), "image/x-icon"), // 0 means 256px
                Arguments.of("image/webp; charset=binary", "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1),
                        "image/webp"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("accepted")
    void acceptsEachImageFormat(String contentType, byte[] body, String storedType) {
        assertThat(CharityLogoFinder.imageType(contentType, body)).contains(storedType);
    }

    /** The start of a square PNG: signature, then the IHDR chunk with its width and height. */
    private static byte[] png(int size) {
        return ByteBuffer.allocate(33)
                .put(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'})
                .putInt(size).putInt(size)
                .array();
    }

    /** An ICO header and directory with one square entry per size (each entry is 16 bytes). */
    private static byte[] ico(int... sizes) {
        byte[] ico = new byte[6 + 16 * sizes.length];
        ico[2] = 1;
        ico[4] = (byte) sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            ico[6 + 16 * i] = (byte) sizes[i];
            ico[7 + 16 * i] = (byte) sizes[i];
        }
        return ico;
    }
}
