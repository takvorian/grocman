package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PATCH /api/v1/stock-entries/{id}} (FM-S-2): absent properties stay unchanged, {@code null} clears.
 *
 * @param version the version read, or header {@code If-Match} (API-C-6)
 */
public record StockEntryPatchRequest(
        Patch<@Size(max = StockEntry.NOTE_MAX_LENGTH) @StorableText String> note,
        @Schema(description = "Choosing one sets tareWeight to its tare, unless tareWeight is sent along; null leaves "
                + "the tare.")
        Patch<Long> containerTypeId,
        @Schema(description = "In grams.") Patch<@PositiveOrZero @Amount BigDecimal> tareWeight,
        @Nullable Long version) {
}
