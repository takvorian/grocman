package de.tiktak.grocman.label.api;

/** A product in the print list (W27.1). */
public record PrintListEntryResponse(Long id, Long version, PrintListProductResponse product, Integer copies) {
}
