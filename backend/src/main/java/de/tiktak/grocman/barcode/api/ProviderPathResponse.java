package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupField;

/** Where a configured service has a value. */
public record ProviderPathResponse(LookupField lookupField, String path) {
}
