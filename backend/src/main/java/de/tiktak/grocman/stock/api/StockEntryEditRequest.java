package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The changes of one stock entry (W06.6): absent properties stay unchanged, {@code null} clears. */
public record StockEntryEditRequest(@NotNull Long stockEntryId,
        @Schema(description = "Of the stock entry as the user has seen it (CONCURRENT_MODIFICATION).")
        @NotNull Long version,
        @Schema(description = "Beside locationId it is the due date of the transfer and wins over its proposal; "
                + "otherwise a correction. null, never expires, is always a correction. NEVER_EXPIRES for a product "
                + "without due date.")
        Patch<LocalDate> dueDate,
        @Schema(description = "Always a correction. Absent: it follows a changed due date if the product is chilled "
                + "some days before it.")
        Patch<LocalDate> chillFrom,
        @Schema(description = "The whole entry is transferred: an active location other than its own (SAME_LOCATION).")
        Patch<@NotNull Long> locationId,
        @Schema(description = "No booking. Choosing one sets tareWeight to its tare, unless tareWeight is sent along; "
                + "null leaves the tare.")
        Patch<Long> containerTypeId,
        @Schema(description = "No booking. In grams.") Patch<@PositiveOrZero @Amount BigDecimal> tareWeight,
        @Schema(description = "No booking.")
        Patch<@Size(max = StockEntry.NOTE_MAX_LENGTH) @StorableText String> note,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {
}
