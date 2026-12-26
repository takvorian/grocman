package de.tiktak.grocman.common.error;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** An amount of a request that is not there, as a problem names it in {@code shortages} (FM-BK-8). */
@Schema(name = "Shortage", description = "An amount of the request that is not there.")
public record Shortage(
        @Schema(description = "Path of the amount, as in errors, e.g. lines[0].amount.") String field,
        @Schema(description = "What was asked for, in the stock unit.") Quantity requested,
        @Schema(description = "What can be booked instead, in the stock unit, exactly; 0 when there is nothing. What "
                + "other lines of the same request take is not counted again.")
        Quantity available,
        @Schema(description = "available in the unit of the request, rounded to 4 places: for display, book available. "
                + "Absent when the request names no unit or the amount cannot be shown in it.")
        @Nullable Quantity availableAsEntered) {

    /** An amount with its unit. */
    @Schema(name = "ShortageQuantity", description = "An amount with its unit.")
    public record Quantity(BigDecimal amount, Long unitId,
            @Schema(description = "Abbreviation of the unit.") String unit) {
    }
}
