package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * A package seen from the stock unit of its product (FM-PR-1).
 *
 * @param amount what the package holds, in the stock unit
 * @param price of one stock unit: the price of the package divided by {@code amount}
 */
record StockUnitPrice(BigDecimal amount, BigDecimal price) {
}
