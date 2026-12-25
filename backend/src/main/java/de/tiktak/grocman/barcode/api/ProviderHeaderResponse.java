package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** A request header of a configured service, without its value (Q-SEC-9). */
public record ProviderHeaderResponse(String name,
        @Schema(description = "False: the stored value can no longer be decrypted (another GROCMAN_SECRET_KEY). The "
                + "service is not asked until the value is entered again or the header is removed.")
        Boolean valueStored) {
}
