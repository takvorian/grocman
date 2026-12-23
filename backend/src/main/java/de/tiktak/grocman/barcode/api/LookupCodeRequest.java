package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.common.validation.StorableText;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The barcode of the product that was looked up. */
public record LookupCodeRequest(@NotNull @StorableText @Size(max = LookupApi.CODE_MAX_LENGTH) String code) {
}
