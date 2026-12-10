package com.example.project_charity.register;

import com.example.project_charity.charitycommission.CharitySearchResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * In-memory fuzzy name search over the register extract, weighted towards bigger charities.
 *
 * <p>Each query word is matched against the charity name's best word: exact match 1.0, the start of a word
 * ("canc" → "cancer") 0.9, one typo 0.75, two typos (long words only) 0.6. A typo is a wrong, missing or
 * extra letter, or two letters swapped ("ofxam" → "oxfam"). Every query word must match something.
 * The text score (mean of the word scores) is then boosted by {@link #INCOME_WEIGHT} × log10(income),
 * so among equally good name matches the bigger charity comes first.
 */
@Component
public class CharityNameIndex {

    /** ~0.27 for a £1bn charity, ~0.15 for £100k: enough to reorder equal matches, not to beat a better one by much. */
    static final double INCOME_WEIGHT = 0.03;
    /** Bonus when the query covers the whole name, e.g. "oxfam" for OXFAM. */
    static final double FULL_NAME_BONUS = 0.05;
    static final double MIN_TEXT_SCORE = 0.6;

    static final double EXACT = 1.0;
    static final double PREFIX = 0.9;
    static final double ONE_TYPO = 0.75;
    static final double TWO_TYPOS = 0.6;

    /** Words that don't need matching for a query to count as the full name. */
    private static final Set<String> FILLER = Set.of("the", "of", "and", "for", "in");

    record Entry(long registeredNumber, String name, double incomeBoost, String[] words) {}

    record Match(Entry entry, double score) {}

    private volatile List<Entry> entries = List.of();

    /** Replaces the whole index. */
    public void load(Collection<RegisterCharity> charities) {
        List<Entry> loaded = new ArrayList<>(charities.size());
        for (RegisterCharity c : charities) {
            String[] words = words(c.name());
            if (words.length > 0) {
                loaded.add(new Entry(c.registeredNumber(), c.name().trim(), incomeBoost(c.latestIncome()), words));
            }
        }
        entries = List.copyOf(loaded);
    }

    public boolean isReady() {
        return !entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    /** How many random picks to try per number wanted before giving up (most entries qualify). */
    static final int RANDOM_TRIES_PER_PICK = 20;

    /**
     * Up to {@code count} different registered numbers picked at random, leaving out charities with no
     * reported income (mostly dormant or very small). Empty until the index is loaded.
     */
    public List<Long> randomRegisteredNumbers(int count, RandomGenerator random) {
        List<Entry> snapshot = entries;
        if (snapshot.isEmpty() || count <= 0) {
            return List.of();
        }
        Set<Long> picked = new LinkedHashSet<>();
        for (int tries = 0; picked.size() < count && tries < count * RANDOM_TRIES_PER_PICK; tries++) {
            Entry e = snapshot.get(random.nextInt(snapshot.size()));
            if (e.incomeBoost() > 0) {
                picked.add(e.registeredNumber());
            }
        }
        return List.copyOf(picked);
    }

    /** The best matches, best first, as main registered charities. */
    public List<CharitySearchResult> search(String query, int limit) {
        String[] queryWords = words(query);
        if (queryWords.length == 0 || limit <= 0) {
            return List.of();
        }
        Comparator<Match> byScore = Comparator.comparingDouble(Match::score);
        PriorityQueue<Match> best = new PriorityQueue<>(byScore);
        for (Entry e : entries) {
            double score = score(queryWords, e);
            if (score > 0) {
                best.add(new Match(e, score));
                if (best.size() > limit) {
                    best.poll();
                }
            }
        }
        return best.stream()
                .sorted(byScore.reversed().thenComparing(m -> m.entry().name()))
                .map(m -> new CharitySearchResult(m.entry().registeredNumber(), 0, m.entry().name(), "R"))
                .toList();
    }

    /** 0 when the name doesn't match the query, otherwise the text score plus the size boost. */
    static double score(String[] queryWords, Entry e) {
        double total = 0;
        for (String q : queryWords) {
            double wordScore = 0;
            for (String w : e.words()) {
                wordScore = Math.max(wordScore, wordScore(q, w));
                if (wordScore == EXACT) {
                    break;
                }
            }
            if (wordScore == 0) {
                return 0;
            }
            total += wordScore;
        }
        double text = total / queryWords.length;
        if (text < MIN_TEXT_SCORE) {
            return 0;
        }
        return text + e.incomeBoost() + (coversWholeName(queryWords, e.words()) ? FULL_NAME_BONUS : 0);
    }

    static double wordScore(String query, String word) {
        if (query.equals(word)) {
            return EXACT;
        }
        if (query.length() >= 3 && word.startsWith(query)) {
            return PREFIX;
        }
        int shorter = Math.min(query.length(), word.length());
        if (shorter < 4 || Math.abs(query.length() - word.length()) > 2) {
            return 0;
        }
        int allowed = shorter >= 7 ? 2 : 1;
        int distance = typos(query, word, allowed);
        if (distance > allowed) {
            return 0;
        }
        return distance == 1 ? ONE_TYPO : TWO_TYPOS;
    }

    private static boolean coversWholeName(String[] queryWords, String[] nameWords) {
        for (String w : nameWords) {
            if (FILLER.contains(w)) {
                continue;
            }
            boolean matched = false;
            for (String q : queryWords) {
                if (wordScore(q, w) > 0) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    /**
     * Optimal string alignment distance (Levenshtein plus swapped neighbours), or max + 1 once it's
     * clearly more than max.
     */
    static int typos(String a, String b, int max) {
        int n = a.length();
        int m = b.length();
        if (Math.abs(n - m) > max) {
            return max + 1;
        }
        int[] twoBack = new int[m + 1];
        int[] previous = new int[m + 1];
        int[] current = new int[m + 1];
        for (int j = 0; j <= m; j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= n; i++) {
            current[0] = i;
            int rowMin = current[0];
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int d = Math.min(Math.min(previous[j] + 1, current[j - 1] + 1), previous[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d = Math.min(d, twoBack[j - 2] + 1);
                }
                current[j] = d;
                rowMin = Math.min(rowMin, d);
            }
            if (rowMin > max) {
                return max + 1;
            }
            int[] spare = twoBack;
            twoBack = previous;
            previous = current;
            current = spare;
        }
        return Math.min(previous[m], max + 1);
    }

    /** Lower case, "&" as "and", punctuation dropped ("st. john's" → "st", "johns"). */
    static String[] words(String text) {
        if (text == null) {
            return new String[0];
        }
        String normalised = text.toLowerCase(Locale.UK)
                .replace("&", " and ")
                .replaceAll("['’`]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
        return normalised.isEmpty() ? new String[0] : Arrays.stream(normalised.split(" ")).toArray(String[]::new);
    }

    private static double incomeBoost(Long income) {
        return income == null || income <= 0 ? 0 : INCOME_WEIGHT * Math.log10(income + 1.0);
    }
}
