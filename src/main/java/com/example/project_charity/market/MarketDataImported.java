package com.example.project_charity.market;

/** Published once a market import has committed: the market data has been replaced. */
public record MarketDataImported(MarketImportResult result) {
}
