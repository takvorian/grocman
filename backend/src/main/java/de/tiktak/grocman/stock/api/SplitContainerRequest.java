package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** The container of a part (FM-CT-4): it replaces container type and tare of the entry together. */
public record SplitContainerRequest(
        @Schema(description = "Absent: none.") @Nullable Long containerTypeId,
        @Schema(description = "In grams. Absent: the tare of the container type.")
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight) {
}
