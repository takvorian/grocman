package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.AttemptResult;
import de.tiktak.grocman.barcode.domain.LookupFailure;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The raw answer of a service beside what GrocMan reads from it (FM-BC-6, W23.3). */
public record ProviderTestResponse(AttemptResult result,
        @Schema(description = "Only with result FAILED.") @Nullable LookupFailure failure,
        @Schema(description = "Absent when there was no answer.") @Nullable RawAnswerResponse raw,
        @Schema(description = "The text found per field.") List<LookupValueResponse> values,
        @Schema(description = "What the wizard would suggest, only with result FOUND.")
        @Nullable ProductSuggestionResponse suggestion) {
}
