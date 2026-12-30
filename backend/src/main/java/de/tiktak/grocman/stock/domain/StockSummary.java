package de.tiktak.grocman.stock.domain;

/** The counters of the start page (W02.1): entries, and products below their minimum stock. */
public record StockSummary(long expired, long expiring, long toChill, long belowMinimum) {
}
