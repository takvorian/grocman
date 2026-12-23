package de.tiktak.grocman.barcode.domain;

/** The outcome of a barcode lookup (FM-P-5); label {@code common.enum.LookupStatus.<VALUE>}. */
public enum LookupStatus {

    /** The barcode belongs to an existing product; no service was asked. */
    KNOWN,
    /** A service knows it: there is a suggestion. */
    FOUND,
    /** No service knows it. */
    NOT_FOUND,
    /** No service knows it, but at least one could not be asked: try again later. */
    UNAVAILABLE,
    /** No EAN-8, UPC-A, EAN-13 or GTIN-14 with the right check digit: no service is asked (FM-BC-4). */
    NOT_SEARCHABLE,
    /** No service is active. */
    NO_SERVICE
}
