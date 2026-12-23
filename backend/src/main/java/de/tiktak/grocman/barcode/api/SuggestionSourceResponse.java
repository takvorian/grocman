package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Where a suggestion comes from; to be shown with it (D34). */
public record SuggestionSourceResponse(@Schema(description = "Name of the service.") String service,
        @Schema(description = "Page of the product at the service.") @Nullable String productAddress,
        @Nullable LicenceResponse dataLicence, @Nullable LicenceResponse pictureLicence) {
}
