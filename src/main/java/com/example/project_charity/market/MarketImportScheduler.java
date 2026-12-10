package com.example.project_charity.market;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/**
 * Runs the market import daily at 04:30 London time (after the register import) when market.import.enabled is true,
 * and once in the background at startup when market.import.on-startup-if-empty is true and there is no market data
 * yet. Both are false by default and in tests; application-dev.properties turns them on.
 */
@Component
public class MarketImportScheduler {

    private final MarketExtractImporter importer;
    private final MarketDataStore store;
    private final boolean enabled;
    private final boolean onStartupIfEmpty;
    private final Executor startupExecutor;

    @Autowired
    public MarketImportScheduler(MarketExtractImporter importer, MarketDataStore store,
                                 @Value("${market.import.enabled:false}") boolean enabled,
                                 @Value("${market.import.on-startup-if-empty:false}") boolean onStartupIfEmpty) {
        this(importer, store, enabled, onStartupIfEmpty, MarketImportScheduler::startDaemonThread);
    }

    MarketImportScheduler(MarketExtractImporter importer, MarketDataStore store, boolean enabled,
                          boolean onStartupIfEmpty, Executor startupExecutor) {
        this.importer = importer;
        this.store = store;
        this.enabled = enabled;
        this.onStartupIfEmpty = onStartupIfEmpty;
        this.startupExecutor = startupExecutor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (onStartupIfEmpty && store.isEmpty()) {
            startupExecutor.execute(importer::refresh);
        }
    }

    @Scheduled(cron = "${market.import.cron:0 30 4 * * *}", zone = "Europe/London")
    public void daily() {
        if (enabled) {
            importer.refresh();
        }
    }

    private static void startDaemonThread(Runnable task) {
        Thread thread = new Thread(task, "market-extract-import");
        thread.setDaemon(true);
        thread.start();
    }
}
