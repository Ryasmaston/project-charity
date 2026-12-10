package com.example.project_charity.market;

import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.model.CharityCategory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Every index, in the order the list shows them: Hidden Gems, Small & Growing, the causes, Well-Run, then personal. */
@Component
public class MarketIndexCatalog {

    /**
     * Each cause list's description, shown on Discover, the methodology page and the JSON API. Mind the classic
     * rule (MarketMethodology): private schools and mainly religious bodies are never listed.
     */
    private static final Map<CharityCategory, String> CAUSE_DESCRIPTIONS = new EnumMap<>(Map.ofEntries(
            Map.entry(CharityCategory.EDUCATION, "Tutoring, adult learning, skills training and education projects "
                    + "that help people learn at every stage of life."),
            Map.entry(CharityCategory.HEALTH, "Medical care, research, hospices and mental health support. They "
                    + "help people get well and stay well."),
            Map.entry(CharityCategory.DISABILITY, "Support, equipment and advocacy for disabled people and their "
                    + "families."),
            Map.entry(CharityCategory.POVERTY, "Food banks, hardship grants and advice for people struggling to "
                    + "make ends meet."),
            Map.entry(CharityCategory.OVERSEAS_AID, "Emergency relief and long-term development work in other "
                    + "countries."),
            Map.entry(CharityCategory.HOUSING, "Homelessness services, shelters and affordable housing, so people "
                    + "have a safe place to live."),
            Map.entry(CharityCategory.RELIGION, "Faith-based charities whose work also reaches the wider community, "
                    + "such as welfare, education or the arts."),
            Map.entry(CharityCategory.ARTS, "Theatres, museums, music, galleries and science projects that bring "
                    + "people together and keep culture alive."),
            Map.entry(CharityCategory.SPORT, "Local clubs and sporting projects that get people active."),
            Map.entry(CharityCategory.ANIMALS, "Rescue centres, sanctuaries and welfare charities that care for "
                    + "animals and protect them from cruelty."),
            Map.entry(CharityCategory.ENVIRONMENT, "Protecting wildlife, green spaces and historic places, and "
                    + "tackling climate change."),
            Map.entry(CharityCategory.COMMUNITY, "Helping communities thrive, with job support, local regeneration "
                    + "and help to start out in work."),
            Map.entry(CharityCategory.ARMED_FORCES, "Support for serving and former armed forces and emergency "
                    + "services personnel and their families."),
            Map.entry(CharityCategory.HUMAN_RIGHTS, "Defending people's rights, fighting discrimination and "
                    + "building understanding between communities."),
            Map.entry(CharityCategory.RECREATION, "Community centres, parks, playgrounds and clubs that give people "
                    + "places to meet and enjoy their free time.")));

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

    private static final String CAUSE_PREFIX = "cause-";

    /** e.g. cause-animals, cause-overseas-aid */
    static String causeId(CharityCategory category) {
        return CAUSE_PREFIX + causeSlug(category);
    }

    /** A cause's part of its Discover URL, e.g. animals, overseas-aid */
    public static String causeSlug(CharityCategory category) {
        return category.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static MarketIndex cause(CharityCategory category) {
        return new MarketIndex(causeId(category), category.getLabel(), CAUSE_DESCRIPTIONS.get(category), Kind.CAUSE,
                category);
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

    /** The cause list for a slug such as animals; empty if there's no such cause. */
    public Optional<MarketIndex> findCause(String slug) {
        return find(CAUSE_PREFIX + slug).filter(index -> index.kind() == Kind.CAUSE);
    }
}
