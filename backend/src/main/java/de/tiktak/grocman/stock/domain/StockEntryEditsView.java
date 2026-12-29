package de.tiktak.grocman.stock.domain;

import java.util.List;

/**
 * Several stock entries after a common change (W06.6).
 *
 * @param transactions in the order they were booked: the transfer, then the correction; those with nothing to book are
 *     missing
 * @param entries as they are now, in the order of the request
 */
public record StockEntryEditsView(List<StockTransactionView> transactions, List<StockEntryView> entries) {
}
