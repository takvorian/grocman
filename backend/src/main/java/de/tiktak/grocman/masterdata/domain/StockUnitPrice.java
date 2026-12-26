package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * A package seen from a stock unit of its product (FM-PR-1).
 *
 * @param unit the stock unit
 * @param amount what the package holds in it, with the decimal places of {@link ProductPrice#STOCK_AMOUNT_SCALE}
 * @param price of one stock unit: the price of the package divided by {@code amount}
 */
record StockUnitPrice(Unit unit, BigDecimal amount, BigDecimal price) {
}
