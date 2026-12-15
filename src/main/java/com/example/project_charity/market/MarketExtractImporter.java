package com.example.project_charity.market;

import com.example.project_charity.market.MarketDataMapper.YearIncome;
import com.example.project_charity.market.MarketDataStore.AreaRecord;
import com.example.project_charity.market.MarketDataStore.CharityRecord;
import com.example.project_charity.market.MarketDataStore.ClassificationRecord;
import com.example.project_charity.market.MarketExtractRows.AnnualReturnRow;
import com.example.project_charity.market.MarketExtractRows.AreaRow;
import com.example.project_charity.market.MarketExtractRows.CharityRow;
import com.example.project_charity.market.MarketExtractRows.ClassificationRow;
import com.example.project_charity.market.MarketExtractRows.PolicyRow;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.service.CharityProfileService;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.MappingIterator;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Imports market data for every registered main charity from the Charity Commission's daily register extract
 * (five files, ~100 MB zipped). Separate from RegisterExtractImporter (fuzzy search), which it doesn't touch.
 * <p>
 * Files are streamed and read one record at a time. Memory stays small: per charity, only the latest two years of
 * income and two filing flags; plus sets of registered numbers (the market, those with key policies, those named
 * Trust or Foundation). All three tables are replaced in one transaction,
 * so a failure leaves the previous data in place.
 */
@Component
public class MarketExtractImporter {

    private static final Logger log = LoggerFactory.getLogger(MarketExtractImporter.class);

    private static final String WHAT = "What";
    private static final String WHO = "Who";
    private static final String HOW = "How";
    /** How code "Makes grants to organisations". */
    static final int MAKES_GRANTS_TO_ORGANISATIONS = 302;

    /** Both wordings each policy has had on the annual return (checked against the real file, Dec 2026). */
    static final Set<String> SAFEGUARDING_POLICIES =
            Set.of("Safeguarding vulnerable beneficiaries", "Safeguarding policy and procedures");
    static final Set<String> COMPLAINTS_POLICIES = Set.of("Complaints handling", "Complaints policy and procedures");

    /** Where each extract file is read from: HTTP in production, fixtures in tests. */
    @FunctionalInterface
    public interface ExtractFiles {
        InputStream open(MarketExtractFile file) throws IOException;
    }

    private final MarketDataStore store;
    private final MarketDataMapper mapper;
    private final OperatingAreaCatalog areas;
    private final Clock clock;
    private final MarketIndexThresholds thresholds;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;
    private final Map<MarketExtractFile, String> urls = new EnumMap<>(MarketExtractFile.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final AtomicBoolean running = new AtomicBoolean();

    public MarketExtractImporter(MarketDataStore store, MarketDataMapper mapper, OperatingAreaCatalog areas, Clock clock,
                                 MarketIndexThresholds thresholds, PlatformTransactionManager transactionManager,
                                 ApplicationEventPublisher events,
                                 @Value("${market.import.charity-url}") String charityUrl,
                                 @Value("${market.import.classification-url}") String classificationUrl,
                                 @Value("${market.import.area-url}") String areaUrl,
                                 @Value("${market.import.annual-return-history-url}") String annualReturnHistoryUrl,
                                 @Value("${market.import.policy-url}") String policyUrl) {
        this.store = store;
        this.mapper = mapper;
        this.areas = areas;
        this.clock = clock;
        this.thresholds = thresholds;
        this.transaction = new TransactionTemplate(transactionManager);
        this.events = events;
        urls.put(MarketExtractFile.CHARITY, charityUrl);
        urls.put(MarketExtractFile.CLASSIFICATION, classificationUrl);
        urls.put(MarketExtractFile.AREA, areaUrl);
        urls.put(MarketExtractFile.ANNUAL_RETURN_HISTORY, annualReturnHistoryUrl);
        urls.put(MarketExtractFile.POLICY, policyUrl);
    }

    /**
     * Downloads the extract files and replaces the market data, then compacts the table. A failure is logged and
     * the existing data kept. Does nothing if an import is already running.
     */
    public MarketImportResult refresh() {
        return refreshFrom(this::download);
    }

    /**
     * {@link #refresh()} from the given files. Only after the import has committed, and outside its transaction,
     * compacts charity_market_data (see {@link MarketDataStore#compact()}); a failed compaction is logged and
     * doesn't undo the import.
     */
    MarketImportResult refreshFrom(ExtractFiles files) {
        if (!running.compareAndSet(false, true)) {
            log.info("Market extract import already running");
            return MarketImportResult.none();
        }
        try {
            MarketImportResult result;
            try {
                result = importFrom(files);
            } catch (Exception e) {
                log.warn("Market extract import failed; keeping the existing data", e);
                return MarketImportResult.none();
            }
            compact();
            return result;
        } finally {
            running.set(false);
        }
    }

    private void compact() {
        long started = System.currentTimeMillis();
        try {
            store.compact();
            log.info("Market data compacted (VACUUM FULL, ANALYZE) in {} ms", System.currentTimeMillis() - started);
        } catch (Exception e) {
            log.warn("Compacting the market data failed after {} ms; the import itself succeeded",
                    System.currentTimeMillis() - started, e);
        }
    }

    /**
     * Imports from the given files, replacing all market data in one transaction, then publishes
     * {@link MarketDataImported} (only if it committed; a failure throws first).
     */
    public MarketImportResult importFrom(ExtractFiles files) throws IOException {
        long started = System.currentTimeMillis();
        resetPeakHeap();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());

        // Read before the transaction starts, so the tables aren't locked while they download
        Map<Long, AnnualReturns> history = annualReturns(files, today);
        Set<Long> keyPolicies = charitiesWithKeyPolicies(files);

        MarketImportResult result;
        try {
            result = transaction.execute(status -> {
                try {
                    return replaceAll(files, history, keyPolicies, now, today);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        log.info("Market extract imported: {} charities, {} classifications, {} areas ({} areas not in the catalog "
                        + "skipped) in {}s; peak heap ~{} MB",
                result.charities(), result.classifications(), result.areas(), result.areasSkipped(),
                (System.currentTimeMillis() - started) / 1000, peakHeapMegabytes());
        events.publishEvent(new MarketDataImported(result));
        return result;
    }

    private MarketImportResult replaceAll(ExtractFiles files, Map<Long, AnnualReturns> history,
                                          Set<Long> keyPolicies, Instant now, LocalDate today) throws IOException {
        store.truncateAll();

        Set<Long> market = new HashSet<>();
        Set<Long> trustOrFoundationNamed = new HashSet<>();
        int charities;
        try (MappingIterator<CharityRow> rows = read(files, MarketExtractFile.CHARITY, CharityRow.class)) {
            charities = store.insertCharities(filter(rows, row -> {
                if (!row.isRegisteredMainCharity() || !market.add(row.registeredNumber())) {
                    return null;
                }
                CharityRecord record = toRecord(row, history.get(row.registeredNumber()),
                        keyPolicies.contains(row.registeredNumber()), now, today);
                if (mapper.mightBeGrantMakingTrust(record.name())) {
                    trustOrFoundationNamed.add(row.registeredNumber());
                }
                return record;
            }));
        }

        Set<Long> grantMakingTrusts = new HashSet<>();
        int classifications;
        try (MappingIterator<ClassificationRow> rows =
                     read(files, MarketExtractFile.CLASSIFICATION, ClassificationRow.class)) {
            classifications = store.insertClassifications(filter(rows, row -> {
                if (!isMainCharityCode(row) || !market.contains(row.registeredNumber())) {
                    return null;
                }
                if (HOW.equalsIgnoreCase(row.type()) && row.code() == MAKES_GRANTS_TO_ORGANISATIONS
                        && trustOrFoundationNamed.contains(row.registeredNumber())) {
                    grantMakingTrusts.add(row.registeredNumber());
                }
                return isWhatOrWho(row) ? new ClassificationRecord(row.registeredNumber(), row.code()) : null;
            }));
        }
        store.markGrantMakingTrusts(grantMakingTrusts);

        // The policy needs each charity's What codes, which are only all stored now
        int failedPolicy = store.markNotClassicUnless(mapper::passesPolicy);
        log.debug("Market import: {} charities failed the classic-charity policy", failedPolicy);

        int[] skipped = {0};
        int areaRows;
        try (MappingIterator<AreaRow> rows = read(files, MarketExtractFile.AREA, AreaRow.class)) {
            areaRows = store.insertAreas(filter(rows, row -> {
                if (row.linkedNumber() == null || row.linkedNumber() != MarketExtractRows.MAIN_CHARITY
                        || !market.contains(row.registeredNumber())) {
                    return null;
                }
                if (!areas.isKnown(row.name())) {
                    skipped[0]++;
                    return null;
                }
                return new AreaRecord(row.registeredNumber(), row.name());
            }));
        }
        store.updateCodeAndAreaCounts(areas.localAuthorities().stream().map(OperatingArea::name).toList());
        return new MarketImportResult(charities, classifications, areaRows, skipped[0]);
    }

    private CharityRecord toRecord(CharityRow row, AnnualReturns years, boolean hasKeyPolicies, Instant now,
                                   LocalDate today) {
        YearIncome latest = years == null ? null : years.latest();
        YearIncome previous = years == null ? null : years.previous();
        Long latestIncome = MarketExtractRows.pounds(row.latestIncome());
        String name = row.name().trim();
        // Name rules only for now: the classification-based policy rules run once the classifications are stored
        boolean classic = mapper.passesPolicy(name, Set.of());
        boolean inGoodStanding = mapper.isInGoodStanding(row.insolvent(), row.inAdministration(),
                row.reportingStatus());
        return new CharityRecord(row.registeredNumber(), name, MarketExtractRows.date(row.dateOfRegistration()),
                MarketExtractRows.date(row.latestYearEnd()), latestIncome,
                MarketExtractRows.pounds(row.latestExpenditure()), previous == null ? null : previous.income(),
                MarketDataMapper.incomeChangePct(latest, previous, today), MarketDataMapper.incomeBand(latestIncome),
                row.insolvent(), row.inAdministration(), row.reportingStatus(), classic, inGoodStanding, now,
                Boolean.TRUE.equals(row.giftAid()), years != null && years.filedOnTime(), hasKeyPolicies,
                CharityProfileService.toLink(row.website()));
    }

    private static boolean isMainCharityCode(ClassificationRow row) {
        return row.registeredNumber() != null && row.code() != null && row.linkedNumber() != null
                && row.linkedNumber() == MarketExtractRows.MAIN_CHARITY;
    }

    private static boolean isWhatOrWho(ClassificationRow row) {
        String code = String.valueOf(row.code());
        return (WHAT.equalsIgnoreCase(row.type()) && CharityCategory.fromCode(code).isPresent())
                || (WHO.equalsIgnoreCase(row.type()) && CharityBeneficiary.fromCode(code).isPresent());
    }

    /**
     * For each charity in the annual return history: its two most recent years with income, and whether every
     * return due in the last market.index.trust.files-on-time-years years (up to today) arrived by its due date.
     */
    private Map<Long, AnnualReturns> annualReturns(ExtractFiles files, LocalDate today) throws IOException {
        LocalDate windowStart = today.minusYears(thresholds.getTrust().getFilesOnTimeYears());
        Map<Long, AnnualReturns> history = new HashMap<>();
        try (MappingIterator<AnnualReturnRow> rows =
                     read(files, MarketExtractFile.ANNUAL_RETURN_HISTORY, AnnualReturnRow.class)) {
            while (rows.hasNext()) {
                AnnualReturnRow row = rows.next();
                if (row.registeredNumber() == null) {
                    continue;
                }
                LocalDate yearEnd = MarketExtractRows.date(row.yearEnd());
                LocalDate due = MarketExtractRows.date(row.dueDate());
                boolean incomeYear = yearEnd != null && row.income() != null;
                boolean dueInWindow = due != null && !due.isBefore(windowStart) && !due.isAfter(today);
                if (!incomeYear && !dueInWindow) {
                    continue;
                }
                AnnualReturns returns = history.computeIfAbsent(row.registeredNumber(), n -> new AnnualReturns());
                if (incomeYear) {
                    returns.offer(yearEnd, MarketExtractRows.pounds(row.income()));
                }
                if (dueInWindow) {
                    returns.returnDue(due, MarketExtractRows.date(row.annualReturnReceived()));
                }
            }
        }
        return history;
    }

    /** Main charities with both a safeguarding and a complaints policy. Holds two sets of numbers. */
    private Set<Long> charitiesWithKeyPolicies(ExtractFiles files) throws IOException {
        Set<Long> safeguarding = new HashSet<>();
        Set<Long> complaints = new HashSet<>();
        try (MappingIterator<PolicyRow> rows = read(files, MarketExtractFile.POLICY, PolicyRow.class)) {
            while (rows.hasNext()) {
                PolicyRow row = rows.next();
                // Set.of(...).contains(null) throws, so check the name first
                if (row.registeredNumber() == null || row.name() == null || row.linkedNumber() == null
                        || row.linkedNumber() != MarketExtractRows.MAIN_CHARITY) {
                    continue;
                }
                if (SAFEGUARDING_POLICIES.contains(row.name())) {
                    safeguarding.add(row.registeredNumber());
                } else if (COMPLAINTS_POLICIES.contains(row.name())) {
                    complaints.add(row.registeredNumber());
                }
            }
        }
        safeguarding.retainAll(complaints);
        return safeguarding;
    }

    /**
     * One charity's annual returns: the two latest distinct year ends seen, with their income, and whether the
     * returns due in the files-on-time window were all received by their due dates.
     */
    static final class AnnualReturns {
        private boolean anyDue;
        private boolean anyLate;
        private LocalDate latestEnd;
        private long latestIncome;
        private LocalDate previousEnd;
        private long previousIncome;

        void offer(LocalDate end, long income) {
            if (end.equals(latestEnd) || end.equals(previousEnd)) {
                return;
            }
            if (latestEnd == null || end.isAfter(latestEnd)) {
                previousEnd = latestEnd;
                previousIncome = latestIncome;
                latestEnd = end;
                latestIncome = income;
            } else if (previousEnd == null || end.isAfter(previousEnd)) {
                previousEnd = end;
                previousIncome = income;
            }
        }

        YearIncome latest() {
            return latestEnd == null ? null : new YearIncome(latestEnd, latestIncome);
        }

        YearIncome previous() {
            return previousEnd == null ? null : new YearIncome(previousEnd, previousIncome);
        }

        /** A return due in the window; never received, or received after its due date, is late. */
        void returnDue(LocalDate due, LocalDate received) {
            anyDue = true;
            if (received == null || received.isAfter(due)) {
                anyLate = true;
            }
        }

        /** At least one return was due in the window, and none was late. */
        boolean filedOnTime() {
            return anyDue && !anyLate;
        }
    }

    /** Opens the file's zip, finds its .json entry and reads it one record at a time. */
    private <T> MappingIterator<T> read(ExtractFiles files, MarketExtractFile file, Class<T> type) throws IOException {
        InputStream zipped = files.open(file);
        ZipInputStream zip = new ZipInputStream(zipped);
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null && !entry.getName().endsWith(".json")) {
            // skip anything that isn't the JSON file
        }
        if (entry == null) {
            zip.close();
            throw new IOException(file.zipName() + " has no .json file");
        }
        return json.readerFor(type).readValues(zip);
    }

    private InputStream download(MarketExtractFile file) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(urls.get(file)))
                .timeout(Duration.ofMinutes(10))
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException(file.zipName() + " download failed: HTTP " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(file.zipName() + " download interrupted", e);
        }
    }

    /** Lazily maps rows, dropping those the mapping turns into null. */
    private static <R, T> Iterator<T> filter(Iterator<R> rows, Function<R, T> mapOrNull) {
        return new Iterator<>() {
            private T next = advance();

            private T advance() {
                while (rows.hasNext()) {
                    T mapped = mapOrNull.apply(rows.next());
                    if (mapped != null) {
                        return mapped;
                    }
                }
                return null;
            }

            @Override
            public boolean hasNext() {
                return next != null;
            }

            @Override
            public T next() {
                if (next == null) {
                    throw new NoSuchElementException();
                }
                T current = next;
                next = advance();
                return current;
            }
        };
    }

    private static void resetPeakHeap() {
        heapPools().forEach(MemoryPoolMXBean::resetPeakUsage);
    }

    /** Sum of the heap pools' peaks since the import started: an upper bound, as it includes uncollected garbage. */
    private static long peakHeapMegabytes() {
        return heapPools().mapToLong(pool -> pool.getPeakUsage().getUsed()).sum() / (1024 * 1024);
    }

    private static Stream<MemoryPoolMXBean> heapPools() {
        return ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(pool -> pool.getType() == MemoryType.HEAP && pool.isValid());
    }
}
