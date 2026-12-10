package com.example.project_charity.market;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * listIndices() counts each public index once, then serves the cached counts until a market import commits.
 * A small Spring context, so the MarketDataImported event really reaches the service's listener.
 */
@SpringJUnitConfig({MarketIndexService.class, MarketIndexCatalog.class})
class MarketIndexOverviewCacheTest {

    private static final int PUBLIC_INDICES = new MarketIndexCatalog().publicIndices().size();

    @Autowired
    private MarketIndexService service;

    @Autowired
    private ApplicationEventPublisher events;

    @MockitoBean
    private MarketIndexStore store;

    @MockitoBean
    private MarketDataService data;

    private void imported() {
        events.publishEvent(new MarketDataImported(new MarketImportResult(10, 20, 30, 0)));
    }

    @Test
    void countsAreCalculatedOnceBetweenImports() {
        imported(); // start from an empty cache whatever ran before
        clearInvocations(store);
        when(store.count(any())).thenReturn(7);

        List<IndexOverview> first = service.listIndices();
        List<IndexOverview> second = service.listIndices();
        service.listIndices();

        assertThat(second).isEqualTo(first);
        assertThat(first).allMatch(o -> o.charityCount() == 7);
        verify(store, times(PUBLIC_INDICES)).count(any());
    }

    @Test
    void countsAreRecalculatedAfterAnImport() {
        imported();
        clearInvocations(store);
        when(store.count(any())).thenReturn(7);
        service.listIndices();

        when(store.count(any())).thenReturn(9);
        imported();
        List<IndexOverview> afterImport = service.listIndices();
        service.listIndices();

        assertThat(afterImport).allMatch(o -> o.charityCount() == 9);
        verify(store, times(2 * PUBLIC_INDICES)).count(any());
    }
}
