package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupPart;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Where the data or the picture of a product was taken from; to be shown with the product (D34). */
public record LookupSourceResponse(LookupPart part, String barcode,
        @Schema(description = "Name of the service when it was asked.") String service,
        @Schema(description = "Page of the product at the service.") @Nullable String productAddress,
        @Nullable LicenceResponse licence, Instant takenAt) {
}
