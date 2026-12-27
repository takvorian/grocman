package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What a transaction did to one stock entry (FM-BK-1). */
public record StockBookingResponse(Long id, Long stockEntryId, Ref product,
        @Schema(description = "The row created the entry.") Boolean entryCreated,
        @Schema(description = "With its sign, in unit.") BigDecimal amount,
        @Schema(description = "The stock unit of the product at the time of the booking.") UnitRef unit,
        @Schema(description = "The amount as it was entered, in enteredUnit; for a correction the "
                + "amount found, not the difference.") @Nullable BigDecimal enteredAmount,
        @Nullable UnitRef enteredUnit,
        @Schema(description = "Price of one stock unit, rounded for display.") @Nullable BigDecimal pricePerUnit,
        @Schema(description = "What amount is worth, with its sign, rounded once to 4 places.")
        @Nullable BigDecimal value,
        @Schema(description = "Absent: it came from outside.") @Nullable Ref locationFrom, Ref locationTo,
        @Schema(description = "Absent: fresh, or it came from outside.") @Nullable StockStateRef stateFrom,
        @Schema(description = "Absent: fresh.") @Nullable StockStateRef stateTo,
        @Nullable LocalDate dueDateOld, @Nullable LocalDate dueDateNew, @Nullable LocalDate chillFromOld,
        @Nullable LocalDate chillFromNew, @Nullable Boolean openedOld, Boolean openedNew) {
}
