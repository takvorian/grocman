package de.tiktak.grocman.barcode.api;

/**
 * The licence of data or pictures from a barcode service (D34): show the name as a link to the text.
 *
 * @param name usual short name, not translated
 */
public record LicenceResponse(String name, String address) {
}
