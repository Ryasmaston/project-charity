package com.example.project_charity.market;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Market data for every registered charity (from the Charity Commission register extract). Login required.
 * Repeat category / beneficiary / area to match any of several, e.g. ?category=ANIMALS&amp;category=ENVIRONMENT.
 */
@RestController
@RequestMapping("/api/markets/charities")
public class MarketDataController {

    private final MarketDataService service;

    public MarketDataController(MarketDataService service) {
        this.service = service;
    }

    @GetMapping
    public List<CharityMarketSummary> search(
            @RequestParam(name = "category", required = false) List<String> categories,
            @RequestParam(name = "beneficiary", required = false) List<String> beneficiaries,
            @RequestParam(name = "area", required = false) List<String> areas,
            @RequestParam(required = false) Long minIncome,
            @RequestParam(required = false) Long maxIncome,
            @RequestParam(required = false) Boolean classicOnly,
            @RequestParam(required = false) Boolean inGoodStandingOnly,
            @RequestParam(required = false) Boolean onAppOnly,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer limit) {
        if ((minIncome != null && minIncome < 0) || (maxIncome != null && maxIncome < 0)) {
            throw badRequest("minIncome and maxIncome can't be negative");
        }
        if (minIncome != null && maxIncome != null && minIncome > maxIncome) {
            throw badRequest("minIncome can't be more than maxIncome");
        }
        if (limit != null && (limit < 1 || limit > MarketFilter.MAX_LIMIT)) {
            throw badRequest("limit must be between 1 and " + MarketFilter.MAX_LIMIT);
        }
        MarketFilter filter = MarketFilter.builder()
                .categories(parseAll(categories, value -> enumValue(CharityCategory.class, value, "category")))
                .beneficiaries(parseAll(beneficiaries, value -> enumValue(CharityBeneficiary.class, value, "beneficiary")))
                .areas(parseAll(areas, this::area))
                .minIncome(minIncome)
                .maxIncome(maxIncome)
                .classicOnly(classicOnly)
                .inGoodStandingOnly(inGoodStandingOnly)
                .onAppOnly(onAppOnly)
                .sort(sort == null ? null : MarketSort.parse(sort).orElseThrow(() ->
                        badRequest("Unknown sort: use " + Arrays.toString(MarketSort.values()))))
                .limit(limit)
                .build();
        return service.search(filter);
    }

    @GetMapping("/{registeredNumber}")
    public CharityMarketSummary find(@PathVariable long registeredNumber) {
        return service.findByRegisteredNumber(registeredNumber).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No registered charity " + registeredNumber));
    }

    private OperatingArea area(String name) {
        return service.area(name).orElseThrow(() -> badRequest("Unknown area: " + name));
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value, String param) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw badRequest("Unknown " + param + ": " + value);
        }
    }

    private static <T> Set<T> parseAll(List<String> values, Function<String, T> parse) {
        return values == null ? null : values.stream().map(parse).collect(Collectors.toSet());
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
