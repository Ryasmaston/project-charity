package com.example.project_charity.market;

import com.example.project_charity.market.MarketDataStore.MarketRow;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Read API over the market data, for the Discover lists, Advanced search and the JSON API. */
@Service
public class MarketDataService {

    private final MarketDataStore store;
    private final TrustCheckEvaluator trustChecks;
    private final Map<String, OperatingArea> areasByName;

    public MarketDataService(MarketDataStore store, OperatingAreaCatalog catalog, TrustCheckEvaluator trustChecks) {
        this.store = store;
        this.trustChecks = trustChecks;
        this.areasByName = Stream.of(catalog.regions(), catalog.localAuthorities(), catalog.countries())
                .flatMap(List::stream)
                .collect(Collectors.toUnmodifiableMap(OperatingArea::name, Function.identity()));
    }

    /** The area with this name, as OperatingAreaCatalog lists it. */
    public Optional<OperatingArea> area(String name) {
        return Optional.ofNullable(name == null ? null : areasByName.get(name));
    }

    /** Any charity in the market, whether or not it is classic or in good standing. */
    public Optional<CharityMarketSummary> findByRegisteredNumber(long registeredNumber) {
        return store.find(registeredNumber).map(row -> summaries(List.of(row)).getFirst());
    }

    /**
     * Each charity's "What" causes (classification codes 101-117), lowest code first. Charities the market
     * data doesn't have, or that have no What codes, are left out of the map.
     */
    public Map<Long, List<CharityCategory>> causesOf(Collection<Long> registeredNumbers) {
        Map<Long, List<CharityCategory>> causes = new LinkedHashMap<>();
        store.classificationCodes(registeredNumbers).forEach((number, codes) -> {
            List<CharityCategory> what = codes.stream()
                    .map(c -> CharityCategory.fromCode(String.valueOf(c)))
                    .flatMap(Optional::stream).toList();
            if (!what.isEmpty()) {
                causes.put(number, what);
            }
        });
        return causes;
    }

    public List<CharityMarketSummary> search(MarketFilter filter) {
        return summaries(store.search(filter));
    }

    /** The rows as summaries, in the same order, with their codes, areas and trust checklists. */
    List<CharityMarketSummary> summaries(List<MarketRow> rows) {
        List<Long> numbers = rows.stream().map(MarketRow::registeredNumber).toList();
        Map<Long, List<Integer>> codes = store.classificationCodes(numbers);
        Map<Long, List<String>> areas = store.areaNames(numbers);
        return rows.stream().map(row -> {
            List<Integer> charityCodes = codes.getOrDefault(row.registeredNumber(), List.of());
            return new CharityMarketSummary(row.registeredNumber(), row.name(), row.incomeBand(), row.latestIncome(),
                    row.latestExpenditure(), row.incomeChangePct(),
                    charityCodes.stream().map(c -> CharityCategory.fromCode(String.valueOf(c)))
                            .flatMap(Optional::stream).toList(),
                    charityCodes.stream().map(c -> CharityBeneficiary.fromCode(String.valueOf(c)))
                            .flatMap(Optional::stream).toList(),
                    areas.getOrDefault(row.registeredNumber(), List.of()).stream()
                            .map(areasByName::get).filter(Objects::nonNull).toList(),
                    row.classic(), row.inGoodStanding(), row.charityId(), row.importedAt(),
                    trustChecks.evaluate(row.trustFacts()));
        }).toList();
    }
}
