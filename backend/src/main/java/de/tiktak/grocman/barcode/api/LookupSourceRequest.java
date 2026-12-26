package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.validation.StorableText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Where the data of a product come from: from the lookup of its barcode, or from the product it is a copy of. */
public record LookupSourceRequest(
        @Schema(description = "The barcode of the product that was looked up.")
        @StorableText @Size(max = LookupApi.CODE_MAX_LENGTH) @Nullable String code,
        @Schema(description = "The product whose data were copied; the copy needs no barcode.")
        @Nullable Long fromProductId) {

    /** @throws ValidationException 400 unless exactly one of the two is there */
    void requireOneOrigin() {
        if (code == null && fromProductId == null) {
            throw new ValidationException(new FieldViolation("code", ErrorCodes.FIELD_REQUIRED));
        }
        if (code != null && fromProductId != null) {
            throw new ValidationException(new FieldViolation("fromProductId", ErrorCodes.FIELD_INVALID));
        }
    }
}
