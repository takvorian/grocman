package de.tiktak.grocman.stock.api;

/** The state of a stock entry (FM-ST-2) as a coloured badge. */
public record StockStateRef(Long id, String name, String color) {
}
