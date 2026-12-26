package de.tiktak.grocman.stock.domain;

import java.util.List;

/** What every booking answers: the transaction with its rows and the entries as they are now (API-STOCK). */
public record BookingView(StockTransactionView transaction, List<StockEntryView> entries) {
}
