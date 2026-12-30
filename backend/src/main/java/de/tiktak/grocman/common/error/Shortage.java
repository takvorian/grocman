package de.tiktak.grocman.common.error;

import de.tiktak.grocman.common.api.UnitAmount;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * An amount of a request that is not there, as a problem names it in {@code shortages} (FM-BK-8 to FM-BK-13). A
 * preview uses the same names and types.
 */
@Schema(name = "Shortage", description = "An amount of the request that is not there.")
public record Shortage(
        @Schema(description = "Path of the amount, as in errors, e.g. lines[0].amount.") String field,
        @Schema(description = Shortage.REQUESTED) UnitAmount requested,
        @Schema(description = Shortage.AVAILABLE) UnitAmount available,
        @Schema(description = Shortage.AVAILABLE_AS_ENTERED) @Nullable UnitAmount availableAsEntered,
        @Schema(description = Shortage.MISSING) UnitAmount missing,
        @Schema(description = Shortage.IN_OTHER_STATES) @Nullable UnitAmount inOtherStates) {

    public static final String REQUESTED = "The amount asked for, in the stock unit.";
    public static final String AVAILABLE = "What the line can take at most, in the stock unit, exactly; 0 when there "
            + "is nothing. What lines served before it take is not counted again. Book this amount to take "
            + "all there is.";
    public static final String AVAILABLE_AS_ENTERED = "available in the unit of the line, rounded to 4 places: for "
            + "display only. What is missing is never computed from it: it is requested minus available, exactly, in "
            + "the stock unit (missing). Absent when the line names no unit or the amount cannot be shown "
            + "in it.";
    public static final String MISSING = "requested minus available, exactly, in the stock unit; above 0.";
    public static final String IN_OTHER_STATES = "Only for a line with productId: what is in stock of the product in "
            + "states the line does not take from (fresh stock counts as one) and no line of the request takes, in the "
            + "stock unit. Absent when there is none.";
}
