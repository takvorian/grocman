package de.tiktak.grocman.masterdata.domain;

/** The answer to "what is this barcode?": the barcode with the content of its package, and its product. */
public record BarcodeLookup(BarcodeView barcode, ScannedProduct product) {
}
