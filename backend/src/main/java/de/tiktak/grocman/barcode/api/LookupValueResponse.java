package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupField;

/** A value found in the answer of a service. */
public record LookupValueResponse(LookupField lookupField, String value) {
}
