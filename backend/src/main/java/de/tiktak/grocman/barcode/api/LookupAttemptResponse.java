package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.AttemptResult;
import de.tiktak.grocman.barcode.domain.LookupFailure;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** A service that was asked. */
public record LookupAttemptResponse(String service, AttemptResult result,
        @Schema(description = "Only with result FAILED.") @Nullable LookupFailure failure,
        @Schema(description = "Answered from the cache.") Boolean cached) {
}
