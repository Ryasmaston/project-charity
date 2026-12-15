package com.example.project_charity.register;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Loads the name index at startup. If the table is still empty (first run), imports the register
 * extract in the background; search falls back to the API until it's done. Refreshes on
 * charity-commission.extract-cron, which is "-" (off) by default.
 * charity-commission.extract-enabled=false turns off downloading (tests).
 */
@Component
public class RegisterExtractScheduler {

    private final RegisterExtractImporter importer;
    private final RegisterCharityStore store;
    private final boolean enabled;

    public RegisterExtractScheduler(RegisterExtractImporter importer, RegisterCharityStore store,
                                    @Value("${charity-commission.extract-enabled:true}") boolean enabled) {
        this.importer = importer;
        this.store = store;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        importer.loadIndex();
        if (enabled && store.isEmpty()) {
            Thread thread = new Thread(importer::refresh, "register-extract-import");
            thread.setDaemon(true);
            thread.start();
        }
    }

    @Scheduled(cron = "${charity-commission.extract-cron:0 0 4 * * *}", zone = "Europe/London")
    public void daily() {
        if (enabled) {
            importer.refresh();
        }
    }
}
