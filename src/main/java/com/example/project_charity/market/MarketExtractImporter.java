package com.example.project_charity.market;

import com.example.project_charity.market.MarketDataMapper.YearIncome;
import com.example.project_charity.market.MarketDataStore.AreaRecord;
import com.example.project_charity.market.MarketDataStore.CharityRecord;
import com.example.project_charity.market.MarketDataStore.ClassificationRecord;
import com.example.project_charity.market.MarketExtractRows.AnnualReturnRow;
import com.example.project_charity.market.MarketExtractRows.AreaRow;
import com.example.project_charity.market.MarketExtractRows.CharityRow;
import com.example.project_charity.market.MarketExtractRows.ClassificationRow;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
 * (four files, ~100 MB zipped). Separate from RegisterExtractImporter (fuzzy search), which it doesn't touch.
 * <p>
 * Files are streamed and read one record at a time. Memory stays small: only the latest two years of income per
 * charity and the set of market registered numbers are held. All three tables are replaced in one transaction,
 * so a failure leaves the previous data in place.
 */
@Component
public class MarketExtractImporter {

    private static final Logger log = LoggerFactory.getLogger(MarketExtractImporter.class);

    private static final String WHAT = "What";
    private static final String WHO = "Who";

    /** Where each extract file is read from: HTTP in production, fixtures in tests. */
    @FunctionalInterface
    public interface ExtractFiles {
        InputStream open(MarketExtractFile file) throws IOException;
    }

    private final MarketDataStore store;
    private final MarketDataMapper mapper;
    private final OperatingAreaCatalog areas;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final Map<MarketExtractFile, String> urls = new EnumMap<>(MarketExtractFile.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final AtomicBoolean running = new AtomicBoolean();

    public MarketExtractImporter(MarketDataStore store, MarketDataMapper mapper, OperatingAreaCatalog areas, Clock clock,
                                 PlatformTransactionManager transactionManager,
                                 @Value("${market.import.charity-url}") String charityUrl,
                                 @Value("${market.import.classification-url}") String classificationUrl,
                                 @Value("${market.import.area-url}") String areaUrl,
                                 @Value("${market.import.annual-return-history-url}") String annualReturnHistoryUrl) {
        this.store = store;
        this.mapper = mapper;
        this.areas = areas;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        urls.put(MarketExtractFile.CHARITY, charityUrl);
        urls.put(MarketExtractFile.CLASSIFICATION, classificationUrl);
        urls.put(MarketExtractFile.AREA, areaUrl);
        urls.put(MarketExtractFile.ANNUAL_RETURN_HISTORY, annualReturnHistoryUrl);
    }

    /**
     * Downloads the extract files and replaces the market data. A failure is logged and the existing data kept.
     * Does nothing if an import is already running.
     */
    public MarketImportResult refresh() {
        if (!running.compareAndSet(false, true)) {
            log.info("Market extract import already running");
            return MarketImportResult.none();
        }
        try {
            return importFrom(this::download);
        } catch (Exception e) {
            log.warn("Market extract import failed; keeping the existing data", e);
            return MarketImportResult.none();
        } finally {
            running.set(false);
        }
    }

    /** Imports from the given files, replacing all market data in one transaction. */
    public MarketImportResult importFrom(ExtractFiles files) throws IOException {
        long started = System.currentTimeMillis();
        resetPeakHeap();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());

        // Read before the transaction starts, so the tables aren't locked while it downloads
        Map<Long, LatestTwoYears> history = latestTwoYears(files);

        MarketImportResult result;
        try {
            result = transaction.execute(status -> {
                try {
                    return replaceAll(files, history, now, today);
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
        return result;
    }

    private MarketImportResult replaceAll(ExtractFiles files, Map<Long, LatestTwoYears> history, Instant now,
                                          LocalDate today) throws IOException {
        store.truncateAll();

        Set<Long> market = new HashSet<>();
        int charities;
        try (MappingIterator<CharityRow> rows = read(files, MarketExtractFile.CHARITY, CharityRow.class)) {
            charities = store.insertCharities(filter(rows, row -> {
                if (!row.isRegisteredMainCharity() || !market.add(row.registeredNumber())) {
                    return null;
                }
                return toRecord(row, history.get(row.registeredNumber()), now, today);
            }));
        }

        int classifications;
        try (MappingIterator<ClassificationRow> rows =
                     read(files, MarketExtractFile.CLASSIFICATION, ClassificationRow.class)) {
            classifications = store.insertClassifications(filter(rows, row ->
                    isWhatOrWho(row) && market.contains(row.registeredNumber())
                            ? new ClassificationRecord(row.registeredNumber(), row.code())
                            : null));
        }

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
        return new MarketImportResult(charities, classifications, areaRows, skipped[0]);
    }

    private CharityRecord toRecord(CharityRow row, LatestTwoYears years, Instant now, LocalDate today) {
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
                row.insolvent(), row.inAdministration(), row.reportingStatus(), classic, inGoodStanding, now);
    }

    private static boolean isWhatOrWho(ClassificationRow row) {
        if (row.registeredNumber() == null || row.code() == null || row.linkedNumber() == null
                || row.linkedNumber() != MarketExtractRows.MAIN_CHARITY) {
            return false;
        }
        String code = String.valueOf(row.code());
        return (WHAT.equalsIgnoreCase(row.type()) && CharityCategory.fromCode(code).isPresent())
                || (WHO.equalsIgnoreCase(row.type()) && CharityBeneficiary.fromCode(code).isPresent());
    }

    /** The two most recent years with income for each charity in the annual return history. */
    private Map<Long, LatestTwoYears> latestTwoYears(ExtractFiles files) throws IOException {
        Map<Long, LatestTwoYears> years = new HashMap<>();
        try (MappingIterator<AnnualReturnRow> rows =
                     read(files, MarketExtractFile.ANNUAL_RETURN_HISTORY, AnnualReturnRow.class)) {
            while (rows.hasNext()) {
                AnnualReturnRow row = rows.next();
                LocalDate yearEnd = MarketExtractRows.date(row.yearEnd());
                if (row.registeredNumber() != null && yearEnd != null && row.income() != null) {
                    years.computeIfAbsent(row.registeredNumber(), n -> new LatestTwoYears())
                            .offer(yearEnd, MarketExtractRows.pounds(row.income()));
                }
            }
        }
        return years;
    }

    /** Keeps the two latest distinct year ends seen, with their income. */
    static final class LatestTwoYears {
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
