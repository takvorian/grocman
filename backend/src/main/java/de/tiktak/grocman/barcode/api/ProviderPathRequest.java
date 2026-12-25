package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.BarcodeProvider;
import de.tiktak.grocman.barcode.domain.LookupField;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Where a configured service has a value (FM-BC-6). */
public record ProviderPathRequest(@NotNull LookupField lookupField,
        @Schema(description = "JSON path to one value: properties ($.product.name, $['name']), positions "
                + "($.items[0]) and the first element with a value ($.values[?(@.id=='208')].amount).",
                example = "$.product.name")
        @NotNull @Size(max = BarcodeProvider.PATH_MAX_LENGTH) String path) {
}
