package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.common.validation.StorableText;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The barcode to test a service with (W23.3). */
public record ProviderTestRequest(@NotNull @StorableText @Size(max = LookupApi.CODE_MAX_LENGTH) String barcode) {
}
