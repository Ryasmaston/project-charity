package com.example.project_charity.service;

import com.example.project_charity.model.CharityNames;
import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharityOverviewResponse;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import com.example.project_charity.charitycommission.RegisterResponses.FinancialYearResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GoverningDocumentResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GovernanceResponse;
import com.example.project_charity.charitycommission.RegisterResponses.OtherRegulatorResponse;
import com.example.project_charity.charitycommission.RegisterResponses.PolicyResponse;
import com.example.project_charity.charitycommission.RegisterResponses.RegulatoryReportResponse;
import com.example.project_charity.register.CharityNameIndex;
import com.example.project_charity.service.CharityProfile.Finances;
import com.example.project_charity.service.CharityProfile.FinancialYear;
import com.example.project_charity.service.CharityProfile.Link;
import com.example.project_charity.service.CharityProfile.PayBand;
import com.example.project_charity.service.CharityProfile.People;
import com.example.project_charity.service.CharityProfile.Report;
import com.example.project_charity.service.CharityProfile.Share;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Builds charity pages from the Charity Commission API, only for classic charities. */
@Service
public class CharityProfileService {

    /**
     * Each search result costs up to two (cached) API calls (details, plus grants for Trusts/Foundations),
     * so only check the top few. The page's extra sections are only loaded when a charity is opened.
     */
    static final int MAX_SEARCH_RESULTS = 10;

    /**
     * Fuzzy candidates to consider. Some won't be classic charities (schools, churches...), so take more
     * than we show; they're checked lazily, best first, until MAX_SEARCH_RESULTS pass.
     */
    static final int MAX_FUZZY_CANDIDATES = 30;

    /** Random picks to check for the random charity button: each costs up to two (cached) API calls. */
    static final int MAX_RANDOM_CANDIDATES = 5;

    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("MMM yyyy", Locale.UK);
    private static final Pattern PAY_BAND = Pattern.compile("band_(\\d+)_(\\d+)");
    private static final String PAY_BAND_OVER = "band_over_500000";

    private final CharityCommissionClient client;
    private final ClassicCharityPolicy policy;
    private final CharityNameIndex nameIndex;
    private final RandomGenerator random;

    @Autowired
    public CharityProfileService(CharityCommissionClient client, ClassicCharityPolicy policy,
                                 CharityNameIndex nameIndex) {
        this(client, policy, nameIndex, new java.util.Random()); // not RandomGenerator.getDefault(): needs jdk.random, missing from the slim JRE image
    }

    // Tests pass a seeded generator
    CharityProfileService(CharityCommissionClient client, ClassicCharityPolicy policy,
                          CharityNameIndex nameIndex, RandomGenerator random) {
        this.client = client;
        this.policy = policy;
        this.nameIndex = nameIndex;
        this.random = random;
    }

    /**
     * The charity's page data, or empty if it doesn't exist or isn't a classic charity.
     * Only the main details are essential: if any other call fails, its section is just left out.
     */
    public Optional<CharityProfile> findClassicCharity(long registeredNumber) {
        return classicDetails(registeredNumber).map(d -> toProfile(registeredNumber, d));
    }

    /**
     * Name search, keeping only classic charities. Uses the fuzzy, size-weighted register index
     * (typos allowed, bigger charities first) once it's loaded, and the API's exact search until then.
     */
    public List<CharitySearchResult> searchClassic(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        if (nameIndex.isReady()) {
            return nameIndex.search(query.trim(), MAX_FUZZY_CANDIDATES).stream()
                    .filter(r -> classicDetails(r.registeredNumber()).isPresent())
                    .limit(MAX_SEARCH_RESULTS)
                    .toList();
        }
        return client.searchByName(query.trim()).stream()
                .filter(r -> r.registeredNumber() != null)
                .filter(r -> ClassicCharityPolicy.REGISTERED.equalsIgnoreCase(r.registrationStatus()))
                .filter(r -> r.suffix() == null || r.suffix() == 0)
                .limit(MAX_SEARCH_RESULTS)
                .filter(r -> classicDetails(r.registeredNumber()).isPresent())
                .toList();
    }

    /**
     * A random classic charity's registered number, for the "random charity" button. Picks from the register
     * index (charities with some income) and checks up to MAX_RANDOM_CANDIDATES of them, since some won't be
     * classic. Empty if the index isn't loaded yet or none of the picks qualify.
     */
    public OptionalLong randomClassicCharity() {
        return nameIndex.randomRegisteredNumbers(MAX_RANDOM_CANDIDATES, random).stream()
                .filter(n -> classicDetails(n).isPresent())
                .mapToLong(Long::longValue)
                .findFirst();
    }

    /**
     * Main details of a classic charity. The grants call is only made for names with Trust or
     * Foundation, the only charities it can exclude.
     */
    private Optional<CharityDetailsResponse> classicDetails(long registeredNumber) {
        return client.getCharityDetails(registeredNumber)
                .filter(policy::passesDetailChecks)
                .filter(d -> !(policy.mightBeGrantMakingTrust(d)
                        && policy.isGrantMakingTrust(d, client.isPrimarilyGrantMaking(registeredNumber))));
    }

    private CharityProfile toProfile(long n, CharityDetailsResponse d) {
        CharityOverviewResponse overview = optional(() -> client.getOverview(n).orElse(null), null);
        GoverningDocumentResponse document = optional(() -> client.getGoverningDocument(n).orElse(null), null);
        GovernanceResponse governance = optional(() -> client.getGovernance(n).orElse(null), null);
        List<FinancialYearResponse> history = optional(() -> client.getFinancialHistory(n), List.of());
        List<PolicyResponse> policies = optional(() -> client.getPolicies(n), List.of());
        List<RegulatoryReportResponse> reports = optional(() -> client.getRegulatoryReports(n), List.of());
        List<OtherRegulatorResponse> regulators = optional(() -> client.getOtherRegulators(n), List.of());

        return CharityProfile.builder()
                .registeredNumber(n)
                .name(CharityNames.display(d.name().trim()))
                .charityType(blankToNull(d.charityType()))
                .registeredSince(longDate(d.dateOfRegistration()))
                .otherNames(otherNames(d))
                .warnings(warnings(d))
                .activities(overview == null ? null : blankToNull(overview.activities()))
                .whatItDoes(descriptions(d, "What"))
                .whoItHelps(descriptions(d, "Who"))
                .howItHelps(descriptions(d, "How"))
                .areasInUk(areasInUk(d))
                .countriesByContinent(countriesByContinent(d))
                .charitableObjects(document == null ? null : blankToNull(document.charitableObjects()))
                .areaOfBenefit(document == null ? null : blankToNull(document.areaOfBenefit()))
                .address(address(d))
                .phone(blankToNull(d.phone()))
                .email(blankToNull(d.email()))
                .website(toLink(d.website()))
                .giftAid(governance == null ? null : governance.giftAid())
                .finances(finances(d))
                .spending(overview == null ? List.of() : spending(overview))
                .incomeSources(overview == null ? List.of() : incomeSources(overview))
                .governmentFunding(overview == null ? null : governmentFunding(overview))
                .history(history(history))
                .people(overview == null ? null : people(overview))
                .payBands(overview == null ? List.of() : payBands(overview))
                .trustees(d.trustees().stream().map(t -> blankToNull(t.name())).filter(Objects::nonNull).toList())
                .policies(policies.stream().map(p -> blankToNull(p.description())).filter(Objects::nonNull).toList())
                .otherRegulators(regulators.stream()
                        .filter(r -> blankToNull(r.name()) != null)
                        .map(r -> new Link(r.name().trim(), toLink(r.website())))
                        .toList())
                .regulatoryReports(reports.stream()
                        .filter(r -> blankToNull(r.name()) != null)
                        .map(r -> new Report(r.name().trim(), toLink(r.url()), longDate(r.datePublished())))
                        .toList())
                .build();
    }

    /** Extra sections are nice to have: an outage on one of them shouldn't take the whole page down. */
    private static <T> T optional(Supplier<T> call, T fallback) {
        try {
            return call.get();
        } catch (CharityCommissionUnavailableException e) {
            return fallback;
        }
    }

    private static List<String> otherNames(CharityDetailsResponse d) {
        return d.otherNames().stream()
                .filter(o -> blankToNull(o.name()) != null)
                .map(o -> CharityNames.display(o.name().trim()) + ("O".equalsIgnoreCase(o.nameType()) ? " (former name)" : ""))
                .distinct()
                .toList();
    }

    private static List<String> warnings(CharityDetailsResponse d) {
        List<String> warnings = new ArrayList<>();
        if (Boolean.TRUE.equals(d.insolvent())) {
            warnings.add("This charity is insolvent.");
        }
        if (Boolean.TRUE.equals(d.inAdministration())) {
            warnings.add("This charity is in administration.");
        }
        if (Boolean.TRUE.equals(d.interimManager())) {
            warnings.add("The Charity Commission has appointed an interim manager to run this charity.");
        }
        String status = d.reportingStatus() == null ? "" : d.reportingStatus().toLowerCase(Locale.UK);
        if (status.contains("overdue") || status.contains("double default")) {
            warnings.add("This charity's annual return or accounts are overdue.");
        }
        return warnings;
    }

    private static List<String> descriptions(CharityDetailsResponse d, String type) {
        return d.classifications().stream()
                .filter(c -> type.equalsIgnoreCase(c.type()))
                .map(Classification::description)
                .map(CharityProfileService::blankToNull)
                .filter(Objects::nonNull)
                .toList();
    }

    /** Regions ("Throughout England") first, then local authorities. A charity has one or the other. */
    private static List<String> areasInUk(CharityDetailsResponse d) {
        return Stream.concat(
                        d.regions().stream().map(CharityDetailsResponse.Region::name),
                        d.localAuthorities().stream().map(CharityDetailsResponse.LocalAuthority::name))
                .map(CharityProfileService::blankToNull)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** Continents in alphabetical order, countries in the order the register lists them. */
    private static Map<String, List<String>> countriesByContinent(CharityDetailsResponse d) {
        Map<String, List<String>> byContinent = new TreeMap<>();
        for (CharityDetailsResponse.Country c : d.countries()) {
            String country = blankToNull(c.country());
            if (country == null) {
                continue;
            }
            String continent = Objects.requireNonNullElse(blankToNull(c.continent()), "Other");
            List<String> countries = byContinent.computeIfAbsent(continent, k -> new ArrayList<>());
            if (!countries.contains(country)) {
                countries.add(country);
            }
        }
        return new LinkedHashMap<>(byContinent);
    }

    private static String address(CharityDetailsResponse d) {
        return Stream.of(d.addressLine1(), d.addressLine2(), d.addressLine3(),
                        d.addressLine4(), d.addressLine5(), d.postcode())
                .map(CharityProfileService::blankToNull)
                .filter(Objects::nonNull)
                .collect(Collectors.collectingAndThen(Collectors.joining(", "), CharityProfileService::blankToNull));
    }

    private static Finances finances(CharityDetailsResponse d) {
        if (d.latestIncome() == null && d.latestExpenditure() == null) {
            return null;
        }
        return new Finances(longDate(d.latestYearEnd()), d.latestIncome(), d.latestExpenditure());
    }

    private static List<Share> spending(CharityOverviewResponse o) {
        return shares(new String[]{"Charitable activities", "Raising funds", "Other"},
                o.spendingCharitableActivities(), o.spendingRaisingFunds(), o.spendingOther());
    }

    private static List<Share> incomeSources(CharityOverviewResponse o) {
        return shares(new String[]{"Donations and legacies", "Charitable activities", "Trading", "Investments", "Other"},
                o.incomeDonationsAndLegacies(), o.incomeCharitableActivities(), o.incomeTrading(),
                o.incomeInvestments(), o.incomeOther());
    }

    /** Positive amounts only, each with its share of the total; empty if there's nothing to show. */
    private static List<Share> shares(String[] labels, Long... amounts) {
        long total = Stream.of(amounts).filter(Objects::nonNull).filter(a -> a > 0).mapToLong(Long::longValue).sum();
        if (total <= 0) {
            return List.of();
        }
        List<Share> shares = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            Long amount = amounts[i];
            if (amount != null && amount > 0) {
                shares.add(new Share(labels[i], amount, (int) Math.round(amount * 100.0 / total)));
            }
        }
        return shares;
    }

    private static Long governmentFunding(CharityOverviewResponse o) {
        long total = Objects.requireNonNullElse(o.incomeGovernmentContracts(), 0L)
                + Objects.requireNonNullElse(o.incomeGovernmentGrants(), 0L);
        return total > 0 ? total : null;
    }

    private static People people(CharityOverviewResponse o) {
        if (o.employees() == null && o.volunteers() == null && o.trustees() == null) {
            return null;
        }
        return new People(o.employees(), o.volunteers(), o.trustees());
    }

    /** Oldest year first, with bar widths relative to the biggest income or spending figure. */
    private static List<FinancialYear> history(List<FinancialYearResponse> years) {
        List<FinancialYearResponse> usable = years.stream()
                .filter(y -> y.periodEnd() != null && (y.income() != null || y.expenditure() != null))
                .sorted(Comparator.comparing(FinancialYearResponse::periodEnd))
                .toList();
        long max = usable.stream()
                .flatMap(y -> Stream.of(y.income(), y.expenditure()))
                .filter(Objects::nonNull)
                .mapToLong(Long::longValue)
                .max().orElse(0);
        if (max <= 0) {
            return List.of();
        }
        return usable.stream().map(y -> {
            long income = Objects.requireNonNullElse(y.income(), 0L);
            long spent = Objects.requireNonNullElse(y.expenditure(), 0L);
            return new FinancialYear(shortDate(y.periodEnd()), income, spent,
                    (int) Math.round(Math.max(income, 0) * 100.0 / max),
                    (int) Math.round(Math.max(spent, 0) * 100.0 / max));
        }).toList();
    }

    /** The band_* fields of the overview with at least one member of staff, lowest band first. */
    static List<PayBand> payBands(CharityOverviewResponse o) {
        record Band(long from, String label, long count) {}
        List<Band> bands = new ArrayList<>();
        o.otherFields().forEach((field, value) -> {
            if (!(value instanceof Number number) || number.longValue() <= 0) {
                return;
            }
            Matcher m = PAY_BAND.matcher(field);
            if (m.matches()) {
                long from = Long.parseLong(m.group(1));
                bands.add(new Band(from, money(from) + " – " + money(Long.parseLong(m.group(2))), number.longValue()));
            } else if (PAY_BAND_OVER.equals(field)) {
                bands.add(new Band(500_001, "Over " + money(500_000), number.longValue()));
            }
        });
        return bands.stream()
                .sorted(Comparator.comparingLong(Band::from))
                .map(b -> new PayBand(b.label(), b.count()))
                .toList();
    }

    private static String money(long amount) {
        return String.format(Locale.UK, "£%,d", amount);
    }

    /** The register stores websites like "www.oxfam.org.uk"; make them clickable. Also used by the market import. */
    public static String toLink(String web) {
        String w = blankToNull(web);
        if (w == null) {
            return null;
        }
        return w.matches("(?i)^https?://.*") ? w : "https://" + w;
    }

    private static String longDate(String date) {
        LocalDate parsed = parseDate(date);
        return parsed == null ? null : parsed.format(LONG_DATE);
    }

    private static String shortDate(String date) {
        LocalDate parsed = parseDate(date);
        return parsed == null ? date : parsed.format(SHORT_DATE);
    }

    /** The register sends dates like "1965-09-07T00:00:00"; only the date part matters. */
    private static LocalDate parseDate(String date) {
        String d = blankToNull(date);
        if (d == null || d.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(d.substring(0, 10));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
