package com.example.project_charity.model;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CharityNames {

    private static final Pattern TOKENS = Pattern.compile("[\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+");
    private static final Pattern LOWERCASE = Pattern.compile("\\p{Ll}");
    private static final Pattern NO_VOWELS = Pattern.compile("[^AEIOUYW]+"); // W and Y: Welsh names (Cwm, Llyn)

    private static final Set<String> SMALL_WORDS = Set.of(
            "a", "an", "and", "as", "at", "by", "for", "from", "in", "into", "of", "on", "or", "the", "to", "with");

    private static final Set<String> ACRONYMS = Set.of(
            "UK", "GB", "CIO", "CIC", "NHS", "PTA", "PTFA", "RNLI", "RSPCA", "YMCA", "YWCA", "USA", "HIV", "AIDS",
            "II", "III", "IV", "VI", "VII", "VIII", "IX", "XI", "XII");
    private static final Set<String> NOT_ACRONYMS = Set.of("ST", "MR", "MRS", "DR", "LTD");

    private CharityNames() {
    }

    public static String display(String name) {
        if (name == null || LOWERCASE.matcher(name).find()) {
            return name;
        }
        StringBuilder out = new StringBuilder(name.length());
        Matcher m = TOKENS.matcher(name);
        String previous = "";
        boolean first = true;
        while (m.find()) {
            String token = m.group();
            if (Character.isLetterOrDigit(token.codePointAt(0))) {
                out.append(word(token, previous, first));
                first = false;
            } else {
                out.append(token);
            }
            previous = token;
        }
        return out.toString();
    }

    private static String word(String word, String before, boolean first) {
        String lower = word.toLowerCase(Locale.UK);
        if (ACRONYMS.contains(word) || (word.length() > 1 && NO_VOWELS.matcher(word).matches()
                && !NOT_ACRONYMS.contains(word) && word.chars().allMatch(Character::isLetter))) {
            return word;
        }
        if (Character.isDigit(word.charAt(0))) {
            return lower;
        }
        if (before.endsWith("'") && word.length() == 1) {
            return lower;
        }
        if (!first && !before.endsWith("(") && SMALL_WORDS.contains(lower)) {
            return lower;
        }
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
