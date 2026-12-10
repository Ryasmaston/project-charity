package com.example.project_charity.market;

import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.model.CharityCategory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Every index, in the order the list shows them: Hidden Gems, Small & Growing, the causes, Well-Run, then personal. */
@Component
public class MarketIndexCatalog {

    private final List<MarketIndex> indices;

    public MarketIndexCatalog() {
        List<MarketIndex> all = new ArrayList<>();
        all.add(new MarketIndex("hidden-gems", "Hidden Gems",
                "Small, focused, active charities you may never have heard of, in a new order every day.",
                Kind.HIDDEN_GEMS, null));
        all.add(new MarketIndex("small-and-growing", "Small & Growing",
                "Small charities whose income grew last year, fastest growth first.", Kind.SMALL_AND_GROWING, null));
        Arrays.stream(CharityCategory.values())
                .filter(c -> c != CharityCategory.GENERAL && c != CharityCategory.OTHER)
                .map(MarketIndexCatalog::cause)
                .forEach(all::add);
        all.add(new MarketIndex("well-run", "Well-Run",
                "Charities that pass all of our trust checks, or all but one.", Kind.WELL_RUN, null));
        all.add(new MarketIndex("for-you", "For You",
                "Focused charities matching the causes, people and places you saved.", Kind.FOR_YOU, null));
        all.add(new MarketIndex("local-heroes", "Local Heroes",
                "Truly local charities working in the areas you saved.", Kind.LOCAL_HEROES, null));
        this.indices = List.copyOf(all);
    }

    /** e.g. cause-animals, cause-overseas-aid */
    static String causeId(CharityCategory category) {
        return "cause-" + category.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static MarketIndex cause(CharityCategory category) {
        return new MarketIndex(causeId(category), category.getLabel(),
                "Focused charities working on " + category.getLabel().toLowerCase(Locale.ROOT)
                        + ", largest first.", Kind.CAUSE, category);
    }

    public List<MarketIndex> all() {
        return indices;
    }

    public List<MarketIndex> publicIndices() {
        return indices.stream().filter(index -> !index.personal()).toList();
    }

    public Optional<MarketIndex> find(String id) {
        return indices.stream().filter(index -> index.id().equals(id)).findFirst();
    }
}
