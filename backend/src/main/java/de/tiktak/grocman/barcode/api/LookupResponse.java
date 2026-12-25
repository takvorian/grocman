package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupStatus;
import de.tiktak.grocman.common.api.Ref;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What a barcode is: a known product, a suggestion for a new one, or nothing (FM-P-5). */
public record LookupResponse(@Schema(description = "The barcode without white space.") String code,
        LookupStatus status,
        @Schema(description = "The existing product, only with status KNOWN.") @Nullable Ref product,
        @Schema(description = "Only with status FOUND.") @Nullable ProductSuggestionResponse suggestion,
        @Schema(description = "Existing products with a similar name, the most similar first: the barcode may belong "
                + "to one of them.") List<Ref> similarProducts,
        @Schema(description = "The services asked, in this order.") List<LookupAttemptResponse> attempts) {
}
