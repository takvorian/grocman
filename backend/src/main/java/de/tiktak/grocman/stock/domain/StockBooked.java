package de.tiktak.grocman.stock.domain;

import java.util.Set;

/**
 * Published by {@link StockLedger} inside the transaction of every booking and every reversal; other modules listen
 * after the commit.
 *
 * @param productIds the products whose stock it changed
 * @param stockEntryIds the entries it created or changed
 */
public record StockBooked(long transactionId, Set<Long> productIds, Set<Long> stockEntryIds) {
}
