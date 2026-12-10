package com.example.project_charity.market;

/** What one market import wrote: rows per table, and areas skipped because they aren't in OperatingAreaCatalog. */
public record MarketImportResult(int charities, int classifications, int areas, int areasSkipped) {

    public static MarketImportResult none() {
        return new MarketImportResult(0, 0, 0, 0);
    }
}
