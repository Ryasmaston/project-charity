package com.example.project_charity.market;

import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.service.UserPreferences;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/** The market indices: rule-based lists of charities (see MarketIndexCatalog, MarketIndexStore). */
@Service
public class MarketIndexService {

    private final MarketIndexCatalog catalog;
    private final MarketIndexStore store;
    private final MarketDataService data;

    /** Counts imports seen, so counts worked out before an import are never cached as current. */
    private final AtomicLong imports = new AtomicLong();
    private volatile CachedOverviews cachedOverviews;

    private record CachedOverviews(long afterImports, List<IndexOverview> overviews) {
    }

    public MarketIndexService(MarketIndexCatalog catalog, MarketIndexStore store, MarketDataService data) {
        this.catalog = catalog;
        this.store = store;
        this.data = data;
    }

    /**
     * Every public index with how many charities match it. Personal indices aren't listed. The counts (about 0.6 s
     * of queries on the full register) are worked out once and kept until the next market import commits.
     */
    public List<IndexOverview> listIndices() {
        long seen = imports.get();
        CachedOverviews cached = cachedOverviews;
        if (cached != null && cached.afterImports() == seen) {
            return cached.overviews();
        }
        List<IndexOverview> overviews = catalog.publicIndices().stream()
                .map(index -> new IndexOverview(index.id(), index.name(), index.description(), store.count(index)))
                .toList();
        cachedOverviews = new CachedOverviews(seen, overviews);
        return overviews;
    }

    /** The market data was replaced: the cached counts are out of date. */
    @EventListener
    public void onMarketDataImported(MarketDataImported event) {
        imports.incrementAndGet();
    }

    /**
     * The index's charities, at most limit (clamped to 1-max results). Empty for an unknown id. prefs is the
     * user account's saved preferences, or empty for anyone else (e.g. a charity account): a personal index then
     * returns needsPreferences and no charities.
     */
    public Optional<IndexResult> getIndex(String id, int limit, Optional<UserPreferences> prefs) {
        return catalog.find(id).map(index -> {
            UserPreferences preferences = prefs.map(MarketIndexService::causesOnly).orElse(UserPreferences.none());
            boolean needsPreferences = index.personal() && (prefs.isEmpty() || index.needsPreferences(preferences));
            List<CharityMarketSummary> charities = needsPreferences ? List.of() : data.summaries(store.find(index,
                    preferences, Math.clamp(limit, 1, store.maxResults())));
            return new IndexResult(index.id(), index.name(), index.description(), index.personal(), needsPreferences,
                    charities);
        });
    }

    /** General and Other aren't offered on the preferences form, so any saved before then are ignored. */
    private static UserPreferences causesOnly(UserPreferences prefs) {
        return new UserPreferences(prefs.what().stream().filter(CharityCategory.causes()::contains)
                .collect(Collectors.toSet()), prefs.who(), prefs.where());
    }
}
