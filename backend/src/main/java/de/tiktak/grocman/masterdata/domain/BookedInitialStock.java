package de.tiktak.grocman.masterdata.domain;

/** The booking that created the initial stock of a product (FM-P-6). */
public record BookedInitialStock(long transactionId, InitialStockType type) {
}
