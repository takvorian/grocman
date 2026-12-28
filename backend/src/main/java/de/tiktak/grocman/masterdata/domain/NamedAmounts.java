package de.tiktak.grocman.masterdata.domain;

/**
 * Which amounts in the stock unit a change of a product names itself. When the stock unit changes, a named one is taken
 * as it is, in the new unit; the others are converted with the stock (FM-U-6, {@link StockUnitChanges}).
 */
public record NamedAmounts(boolean quickConsumeAmount, boolean minStockAmount) {
}
