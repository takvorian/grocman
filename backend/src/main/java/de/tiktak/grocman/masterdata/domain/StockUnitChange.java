package de.tiktak.grocman.masterdata.domain;

/**
 * Another stock unit for a product (FM-U-6).
 *
 * @param product as it still is, locked
 * @param newUnit another unit than its present stock unit
 */
public record StockUnitChange(Product product, Unit newUnit) {
}
