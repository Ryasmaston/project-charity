package com.example.project_charity.market;

import org.junit.jupiter.api.Test;

import java.util.concurrent.Executor;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketImportSchedulerTest {

    private final MarketExtractImporter importer = mock(MarketExtractImporter.class);
    private final MarketDataStore store = mock(MarketDataStore.class);
    private final Executor runNow = Runnable::run;

    private MarketImportScheduler scheduler(boolean enabled, boolean onStartupIfEmpty) {
        return new MarketImportScheduler(importer, store, enabled, onStartupIfEmpty, runNow);
    }

    @Test
    void dailyImportRunsWhenEnabled() {
        scheduler(true, false).daily();

        verify(importer).refresh();
    }

    @Test
    void dailyImportDoesNothingWhenDisabled() {
        scheduler(false, false).daily();

        verify(importer, never()).refresh();
    }

    @Test
    void startupImportRunsWhenTurnedOnAndTableIsEmpty() {
        when(store.isEmpty()).thenReturn(true);

        scheduler(false, true).onStartup();

        verify(importer).refresh();
    }

    @Test
    void startupImportSkippedWhenTableHasData() {
        when(store.isEmpty()).thenReturn(false);

        scheduler(true, true).onStartup();

        verify(importer, never()).refresh();
    }

    @Test
    void startupImportSkippedWhenTurnedOff() {
        when(store.isEmpty()).thenReturn(true);

        scheduler(true, false).onStartup();

        verify(importer, never()).refresh();
        verify(store, never()).isEmpty();
    }
}
