package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.common.validation.StorableText;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Takes over the picture the lookup of a barcode found (FM-P-9).
 *
 * @param code a barcode of the product; the server takes the address of the picture from its own lookup
 * @param version the version of the product read
 */
public record LookupPictureRequest(@NotNull @StorableText @Size(max = LookupApi.CODE_MAX_LENGTH) String code,
        @Nullable Long version) {
}
