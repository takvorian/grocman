package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code PUT /api/v1/barcode-providers/order} (W23.3).
 *
 * @param providers every service exactly once, in the order they shall be asked, each with the version read
 */
public record BarcodeProviderOrderRequest(
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull @Valid ProviderOrderEntry> providers) {
}
