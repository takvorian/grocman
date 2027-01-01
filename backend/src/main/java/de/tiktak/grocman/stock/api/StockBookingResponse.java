package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockStateRef;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What a transaction did to one stock entry (FM-BK-1). */
public record StockBookingResponse(Long id, Long stockEntryId, Ref product,
        @Schema(description = "The row created the entry.") Boolean entryCreated,
        @Schema(description = "What the booking changed, with its sign, in unit; 0 when the entry was opened, moved "
                + "or got another date as a whole.") BigDecimal amount,
        @Schema(description = "What the entry held before, in unit. Absent: the row created it.")
        @Nullable BigDecimal amountOld,
        @Schema(description = "What the entry held afterwards, in unit.") BigDecimal amountNew,
        @Schema(description = "The stock unit of the product at the time of the booking.") UnitRef unit,
        @Schema(description = "The amount as it was entered, in enteredUnit; for a correction the "
                + "amount found, not the difference. When a state change turned a whole entry, the amount that went "
                + "in, not the one that came out (amountNew). When it turned a part, the row of the entry it was "
                + "taken from has the amount that went in, and the row that created the entry of the part "
                + "(entryCreated) the result as it was entered, absent if none was entered.")
        @Nullable BigDecimal enteredAmount,
        @Nullable UnitRef enteredUnit,
        @Schema(description = "Price of one stock unit, rounded for display.") @Nullable BigDecimal pricePerUnit,
        @Schema(description = "What the booking added to the value of the entry, negative for what it took, "
                + "rounded once to 4 places: what amount is worth, unless the price changed with it (MERGE, "
                + "STATE_CHANGE). If all entries of a merge or a state change have a price, its rows add up to 0, "
                + "but for rounding. Absent: no price before or afterwards.")
        @Nullable BigDecimal value,
        @Schema(description = "Absent: it came from outside.") @Nullable Ref locationFrom, Ref locationTo,
        @Schema(description = "Absent: fresh, or it came from outside.") @Nullable StockStateRef stateFrom,
        @Schema(description = "Absent: fresh.") @Nullable StockStateRef stateTo,
        @Nullable LocalDate dueDateOld, @Nullable LocalDate dueDateNew, @Nullable LocalDate chillFromOld,
        @Nullable LocalDate chillFromNew, @Nullable Boolean openedOld, Boolean openedNew) {
}
