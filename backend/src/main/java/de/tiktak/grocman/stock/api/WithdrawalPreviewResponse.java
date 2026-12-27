package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitAmount;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.common.error.Shortage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A consumption or spoilage as it would be booked (FM-BK-8, FM-BK-9). What a line asks for and what is there has the
 * names and types of a {@link Shortage}.
 */
public record WithdrawalPreviewResponse(Instant occurredAt,
        @Schema(description = "The key asked for, else the default key (FM-BK-4). Only a proposal: a booking without "
                + "keyId gets no key.")
        @Nullable BookingKeyRef key,
        @Schema(description = "The booking is refused without a key.") Boolean keyRequired,
        List<WithdrawalPreviewLineResponse> lines) {

    /** A line and the entries it may take from. */
    public record WithdrawalPreviewLineResponse(Ref product,
            @Schema(description = "The entry the line names.") @Nullable Long stockEntryId,
            @Schema(description = "The state it takes from. Absent: fresh.") @Nullable StockStateRef state,
            @Schema(description = "As entered.") @Nullable BigDecimal amount, @Nullable UnitRef unit,
            @Schema(description = Shortage.REQUESTED + " Absent as long as none is given.")
            @Nullable UnitAmount requested,
            @Schema(description = Shortage.AVAILABLE) UnitAmount available,
            @Schema(description = Shortage.AVAILABLE_AS_ENTERED) @Nullable UnitAmount availableAsEntered,
            @Schema(description = "What is not there, in the stock unit, exactly: the booking would be refused. "
                    + "Absent: the stock suffices. Never compute it from availableAsEntered, which is rounded.")
            @Nullable UnitAmount missing,
            @Schema(description = Shortage.IN_OTHER_STATES) @Nullable UnitAmount inOtherStates,
            @Schema(description = "Every entry the line may take from, in the order in which they are to be used "
                    + "(FM-S-4), also those it does not need. Expired ones are not left out: compare their dueDate.")
            List<WithdrawalPreviewEntryResponse> entries) {
    }

    /** What a line takes from a stock entry. */
    public record WithdrawalPreviewEntryResponse(@Schema(description = "As it is now.") StockEntryResponse entry,
            @Schema(description = "Absent: the line does not need this entry.") @Nullable StockAmountResponse taken,
            @Schema(description = "What taken is worth, rounded once to 4 places. Absent without a price.")
            @Nullable BigDecimal value,
            @Schema(description = "What stays in the entry after all lines of the request.")
            StockAmountResponse rest) {
    }
}
