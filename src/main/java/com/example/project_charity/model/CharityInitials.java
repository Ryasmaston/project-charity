package com.example.project_charity.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The initials in a charity's circle (fragments/charity-avatar.html): the first letters of the first two words,
 * skipping small words and punctuation, e.g. "The Royal British Legion" → "RB". Case doesn't matter, so the
 * register's block capitals give the same result as CharityNames' title case.
 */
public final class CharityInitials {

    private static final Set<String> SMALL_WORDS = Set.of("the", "of", "and", "for", "in");

    private CharityInitials() {
    }

    public static String of(String name) {
        // Apostrophes are dropped so "Barnardo's" stays one word; other punctuation (& . brackets) splits words
        String words = name == null ? "" : name.replaceAll("['’]", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        String initials = Arrays.stream(words.split(" "))
                .filter(word -> !word.isEmpty() && !SMALL_WORDS.contains(word.toLowerCase(Locale.ROOT)))
                .limit(2)
                .map(word -> word.substring(0, 1))
                .collect(Collectors.joining());
        if (initials.isEmpty()) {
            initials = words.isEmpty() ? "?" : words.substring(0, 1);
        }
        return initials.toUpperCase(Locale.ROOT);
    }
}
