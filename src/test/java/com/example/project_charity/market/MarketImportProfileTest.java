package com.example.project_charity.market;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// Loads the full context (unlike @DataJpaTest), so the startup listener and the test profile's properties
// really apply. The importer is a mock, so even a wrongly enabled import can't download anything.
@SpringBootTest
@ActiveProfiles("test")
class MarketImportProfileTest {

    @MockitoBean
    private MarketExtractImporter importer;

    @Autowired
    private MarketImportScheduler scheduler;

    @Test
    void noImportRunsUnderTheTestProfile() {
        // The startup listener has already run by now; the daily job is the other way in
        scheduler.daily();
        scheduler.onStartup();

        verify(importer, never()).refresh();
    }
}
