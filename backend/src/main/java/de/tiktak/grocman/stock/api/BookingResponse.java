package de.tiktak.grocman.stock.api;

import java.util.List;

/**
 * What every booking answers (API-STOCK): the transaction with its rows, and the entries it changed as they are after
 * it, in the order of the rows.
 */
public record BookingResponse(StockTransactionResponse transaction, List<StockEntryResponse> entries) {
}
