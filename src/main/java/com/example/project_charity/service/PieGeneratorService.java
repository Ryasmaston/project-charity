package com.example.project_charity.service;

import com.example.project_charity.embedding.CharityEmbeddingStore;
import com.example.project_charity.embedding.CharityEmbeddingStore.CharityMatch;
import com.example.project_charity.embedding.EmbeddingUnavailableException;
import com.example.project_charity.embedding.VoyageClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Experimental: turns a paragraph about what someone cares about into a suggested pie. The paragraph is embedded
 * with Voyage and compared, by pgvector, with each charity's embedded description (loaded offline: scripts/embeddings).
 * Nothing is saved: the result opens in the pie editor, and saving goes through PieService like any new pie.
 */
@Service
public class PieGeneratorService {

    public static final int MIN_LENGTH = 20;
    public static final int MAX_LENGTH = 1000;

    static final int CANDIDATES = 30;
    static final int MIN_SLICES = 2;
    static final int MAX_SLICES = 5;
    // Below this cosine similarity a charity isn't a match at all; picks must also be within RELATIVE_FLOOR of the best.
    // Tuned by eye for voyage-4-lite: query/document similarities for a good match are typically 0.4-0.6.
    static final double ABSOLUTE_FLOOR = 0.25;
    static final double RELATIVE_FLOOR = 0.8;
    // Maximal marginal relevance: 1 would rank by relevance alone, lower values favour charities unlike those picked
    static final double MMR_LAMBDA = 0.7;
    // Softmax temperature for the percentages: a 0.05 lead in similarity gives about 1.6 times the share
    static final double TEMPERATURE = 0.1;

    /** A suggested pie: a name and slices, for the editor. */
    public record PieDraft(String name, List<DraftSlice> slices) {}

    /**
     * One suggested charity, with what the editor's preview shows so the user can judge it without leaving the page:
     * its register number (for its page), what it does, its causes and who it helps, and its latest income (pounds).
     * The last three may be null.
     */
    public record DraftSlice(Long charityId, String charityName, int percentage, long charityNumber,
                             String activities, List<String> tags, Long latestIncome) {}

    private final VoyageClient voyage;
    private final CharityEmbeddingStore store;
    private final boolean enabled;

    public PieGeneratorService(VoyageClient voyage, CharityEmbeddingStore store,
                               @Value("${pie-generator.enabled:false}") boolean enabled) {
        this.voyage = voyage;
        this.store = store;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public PieDraft generate(String paragraph) {
        if (!enabled) {
            throw new PieGeneratorUnavailableException("The pie generator isn't turned on");
        }
        if (!voyage.configured()) {
            throw new PieGeneratorUnavailableException("The pie generator has no Voyage API key (set VOYAGE_API_KEY)");
        }
        String text = paragraph == null ? "" : paragraph.strip();
        if (text.length() < MIN_LENGTH || text.length() > MAX_LENGTH) {
            throw new InvalidPieException("Describe what you care about in " + MIN_LENGTH + " to " + MAX_LENGTH
                    + " characters");
        }

        float[] query;
        try {
            query = voyage.embedQuery(text);
        } catch (EmbeddingUnavailableException e) {
            throw new PieGeneratorUnavailableException("The pie generator can't be reached right now", e);
        }
        List<CharityMatch> candidates = store.nearest(query, voyage.model(), CANDIDATES);
        if (candidates.isEmpty() && !store.hasEmbeddings(voyage.model())) {
            throw new PieGeneratorUnavailableException("The pie generator has no charity data yet");
        }

        List<CharityMatch> picks = pick(candidates);
        if (picks.size() < MIN_SLICES) {
            throw new InvalidPieException("We couldn't find charities that match that well. "
                    + "Try saying more about the causes or people you want to help.");
        }
        int[] percentages = percentages(picks.stream().mapToDouble(CharityMatch::similarity).toArray());
        List<DraftSlice> slices = new ArrayList<>();
        for (int i = 0; i < picks.size(); i++) {
            CharityMatch pick = picks.get(i);
            slices.add(new DraftSlice(pick.charityId(), pick.name(), percentages[i], pick.charityNumber(),
                    pick.activities(), tags(pick.tags()), pick.latestIncome()));
        }
        slices.sort(Comparator.comparingInt(DraftSlice::percentage).reversed());
        return new PieDraft(suggestedName(text), slices);
    }

    /**
     * Up to MAX_SLICES good matches that aren't too alike (MMR), so five near-identical food banks don't fill the pie.
     * candidates: nearest first.
     */
    static List<CharityMatch> pick(List<CharityMatch> candidates) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        double best = candidates.stream().mapToDouble(CharityMatch::similarity).max().orElse(0);
        double floor = Math.max(ABSOLUTE_FLOOR, best * RELATIVE_FLOOR);
        List<CharityMatch> pool = new ArrayList<>(candidates.stream().filter(c -> c.similarity() >= floor).toList());
        List<CharityMatch> picked = new ArrayList<>();
        while (!pool.isEmpty() && picked.size() < MAX_SLICES) {
            CharityMatch next = null;
            double nextScore = Double.NEGATIVE_INFINITY;
            for (CharityMatch c : pool) {
                double redundancy = picked.stream().mapToDouble(p -> cosine(c.vector(), p.vector())).max().orElse(0);
                double score = MMR_LAMBDA * c.similarity() - (1 - MMR_LAMBDA) * redundancy;
                if (score > nextScore) {
                    next = c;
                    nextScore = score;
                }
            }
            picked.add(next);
            pool.remove(next);
        }
        return picked;
    }

    /** Whole percentages from a softmax of the similarities, summing to exactly 100 (largest remainder), each >= 1. */
    static int[] percentages(double[] similarities) {
        double max = Arrays.stream(similarities).max().orElse(0);
        double[] weights = Arrays.stream(similarities).map(s -> Math.exp((s - max) / TEMPERATURE)).toArray();
        double total = Arrays.stream(weights).sum();
        int n = weights.length;
        double[] exact = new double[n];
        int[] result = new int[n];
        int assigned = 0;
        for (int i = 0; i < n; i++) {
            exact[i] = 100 * weights[i] / total;
            result[i] = Math.max(1, (int) Math.floor(exact[i]));
            assigned += result[i];
        }
        // Hand out what's left (or take back any excess from the max(1, …) floor) by remainder
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble((Integer i) -> exact[i] - Math.floor(exact[i])).reversed());
        for (int k = 0; assigned < 100; k = (k + 1) % n) {
            result[order[k]]++;
            assigned++;
        }
        for (int k = n - 1; assigned > 100; k = (k - 1 + n) % n) {
            if (result[order[k]] > 1) {
                result[order[k]]--;
                assigned--;
            }
        }
        return result;
    }

    static List<String> tags(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(",")).map(String::strip).filter(t -> !t.isEmpty()).toList();
    }

    static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return na == 0 || nb == 0 ? 0 : dot / Math.sqrt(na * nb);
    }

    /** The paragraph's first few words, as a starting name the user will likely change (pie names are at most 50). */
    static String suggestedName(String paragraph) {
        String[] words = paragraph.replaceAll("[^\\p{L}\\p{N}' -]", " ").strip().split("\\s+");
        StringBuilder name = new StringBuilder();
        int count = 0;
        for (String word : words) {
            if (word.isEmpty() || count == 5 || name.length() + word.length() + 1 > 40) {
                break;
            }
            count++;
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(word);
        }
        if (name.isEmpty()) {
            return "My generated pie";
        }
        return name.substring(0, 1).toUpperCase(Locale.UK) + name.substring(1);
    }
}
