package com.example.project_charity.market;

import com.example.project_charity.service.ClassicCharityPolicy;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * After an import commits, and only then, the importer announces it (MarketDataImported, which clears cached index
 * counts) and the scheduled import compacts charity_market_data (VACUUM FULL, ANALYZE). The store, transaction
 * manager and event publisher are mocks: this checks the order of the steps, not the SQL.
 */
class MarketImportCompactTest {

    private final MarketDataStore store = mock(MarketDataStore.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private MarketExtractImporter importer;

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        importer = new MarketExtractImporter(store, new MarketDataMapper(new ClassicCharityPolicy()),
                new OperatingAreaCatalog(), Clock.fixed(Instant.parse("2026-12-10T05:30:00Z"), ZoneOffset.UTC),
                new MarketIndexThresholds(), transactions, events, "unused", "unused", "unused", "unused", "unused");
    }

    @Test
    void compactsAfterTheImportCommits() {
        when(store.insertCharities(any())).thenReturn(4);

        MarketImportResult result = importer.refreshFrom(MarketExtractImporterTest::fixture);

        assertThat(result.charities()).isEqualTo(4);
        InOrder order = inOrder(transactions, store);
        order.verify(transactions).commit(any());
        order.verify(store).compact();
    }

    @Test
    void announcesTheImportAfterItCommits() {
        when(store.insertCharities(any())).thenReturn(4);

        importer.refreshFrom(MarketExtractImporterTest::fixture);

        InOrder order = inOrder(transactions, events);
        order.verify(transactions).commit(any());
        order.verify(events).publishEvent(new MarketDataImported(new MarketImportResult(4, 0, 0, 0)));
    }

    @Test
    void doesNotAnnounceAFailedImport() {
        when(store.insertAreas(any())).thenThrow(new IllegalStateException("database went away"));

        importer.refreshFrom(MarketExtractImporterTest::fixture);
        importer.refreshFrom(file -> {
            throw new IOException("download failed");
        });

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void doesNotCompactWhenAFileCantBeRead() {
        MarketImportResult result = importer.refreshFrom(file -> {
            throw new IOException("download failed");
        });

        assertThat(result).isEqualTo(MarketImportResult.none());
        verify(store, never()).compact();
    }

    @Test
    void doesNotCompactWhenTheImportFailsPartwayAndRollsBack() {
        when(store.insertAreas(any())).thenThrow(new IllegalStateException("database went away"));

        MarketImportResult result = importer.refreshFrom(MarketExtractImporterTest::fixture);

        assertThat(result).isEqualTo(MarketImportResult.none());
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
        verify(store, never()).compact();
    }

    @Test
    void aFailedCompactStillKeepsTheCommittedImport() {
        when(store.insertCharities(any())).thenReturn(4);
        doThrow(new IllegalStateException("lock timeout")).when(store).compact();

        MarketImportResult result = importer.refreshFrom(MarketExtractImporterTest::fixture);

        assertThat(result.charities()).isEqualTo(4);
    }
}
