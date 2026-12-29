package de.tiktak.grocman.masterdata.domain;

/** Something is counted in {@code unitId} and belongs to the package of a barcode. */
public record CountedPackage(long barcodeId, long unitId) {
}
