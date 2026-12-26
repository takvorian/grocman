package de.tiktak.grocman.stock.domain;

import java.util.List;

/** A transaction with its rows, just booked or read again. */
record BookedTransaction(StockTransaction transaction, List<StockBooking> rows) {
}
