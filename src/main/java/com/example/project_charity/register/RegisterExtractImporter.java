package com.example.project_charity.register;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MappingIterator;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loads the Charity Commission's daily full-register extract (publicextract.charity.zip, ~57 MB zipped,
 * ~500 MB of JSON) into the charities table and the in-memory {@link CharityNameIndex}.
 * The file is streamed and read one record at a time: it is never held in memory or stored.
 * Only registered main charities (linked_charity_number 0, ~170k) are kept.
 */
@Component
public class RegisterExtractImporter {

    private static final Logger log = LoggerFactory.getLogger(RegisterExtractImporter.class);

    static final String REGISTERED = "Registered";
    private static final int MAIN_CHARITY = 0;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ExtractRow(
            @JsonProperty("registered_charity_number") Long registeredNumber,
            @JsonProperty("linked_charity_number") Integer linkedNumber,
            @JsonProperty("charity_name") String name,
            @JsonProperty("charity_registration_status") String status,
            @JsonProperty("latest_income") Double latestIncome) {

        boolean isRegisteredMainCharity() {
            return registeredNumber != null && linkedNumber != null && linkedNumber == MAIN_CHARITY
                    && REGISTERED.equalsIgnoreCase(status) && name != null && !name.isBlank();
        }

        RegisterCharity toCharity() {
            return new RegisterCharity(registeredNumber, name.trim(),
                    latestIncome == null ? null : Math.round(latestIncome));
        }
    }

    private final RegisterCharityStore store;
    private final CharityNameIndex index;
    private final String extractUrl;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final AtomicBoolean running = new AtomicBoolean();

    public RegisterExtractImporter(RegisterCharityStore store, CharityNameIndex index,
                                   @Value("${charity-commission.extract-url}") String extractUrl) {
        this.store = store;
        this.index = index;
        this.extractUrl = extractUrl;
    }

    /** Loads the index from the table, e.g. at startup. */
    public void loadIndex() {
        index.load(store.findAll());
        log.info("Charity name index loaded: {} charities", index.size());
    }

    /**
     * Downloads the extract and replaces the table and index. A failure is logged and the existing
     * data kept (an import is all-or-nothing). Does nothing if a refresh is already running. Returns the number of charities imported.
     */
    public int refresh() {
        if (!running.compareAndSet(false, true)) {
            log.info("Register extract import already running");
            return 0;
        }
        long started = System.currentTimeMillis();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(extractUrl))
                    .timeout(Duration.ofMinutes(10))
                    .GET()
                    .build();
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    log.warn("Register extract download failed: HTTP {}", response.statusCode());
                    return 0;
                }
                int imported = importFrom(body);
                log.info("Register extract imported: {} charities in {}s",
                        imported, (System.currentTimeMillis() - started) / 1000);
                return imported;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Register extract import interrupted");
            return 0;
        } catch (Exception e) {
            log.warn("Register extract import failed; keeping the existing data", e);
            return 0;
        } finally {
            running.set(false);
        }
    }

    /** Imports a zipped extract (its first .json entry), upserting into charities, then reloads the index. */
    public int importFrom(InputStream zipped) throws IOException {
        ZipInputStream zip = new ZipInputStream(zipped);
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null && !entry.getName().endsWith(".json")) {
            // skip anything that isn't the JSON file
        }
        if (entry == null) {
            throw new IOException("Register extract has no .json file");
        }
        int imported;
        try (MappingIterator<ExtractRow> rows = mapper.readerFor(ExtractRow.class).readValues(zip)) {
            imported = store.upsertAll(registeredMainCharities(rows));
        }
        loadIndex();
        return imported;
    }

    private static Iterator<RegisterCharity> registeredMainCharities(Iterator<ExtractRow> rows) {
        return new Iterator<>() {
            private RegisterCharity next = advance();

            private RegisterCharity advance() {
                while (rows.hasNext()) {
                    ExtractRow row = rows.next();
                    if (row.isRegisteredMainCharity()) {
                        return row.toCharity();
                    }
                }
                return null;
            }

            @Override
            public boolean hasNext() {
                return next != null;
            }

            @Override
            public RegisterCharity next() {
                if (next == null) {
                    throw new NoSuchElementException();
                }
                RegisterCharity current = next;
                next = advance();
                return current;
            }
        };
    }
}
