package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;

/** The latest day with a price that counts of a barcode at a store, per unit it was recorded in (query result). */
public record StoreBarcodeDay(long productBarcodeId, long storeId, long unitId, LocalDate date) {
}
