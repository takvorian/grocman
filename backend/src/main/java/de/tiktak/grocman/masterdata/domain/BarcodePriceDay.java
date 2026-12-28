package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;

/** The latest day on which a package with a barcode was bought at a price that counts (query result). */
public record BarcodePriceDay(long productBarcodeId, LocalDate date) {
}
