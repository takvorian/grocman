package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.TransitionDueMode;
import de.tiktak.grocman.stock.api.DivisionPreviewResponse.DivisionPreviewPartResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** State changes as they would be booked (FM-BK-15). */
public record StateChangePreviewResponse(Instant occurredAt,
        @Schema(description = "The key asked for, else the default key (FM-BK-4). Only a proposal: a booking without "
                + "keyId gets no key.")
        @Nullable BookingKeyRef key,
        @Schema(description = "The booking is refused without a key.") Boolean keyRequired,
        @Schema(description = "One per line of the request, in their order.")
        List<StateChangePreviewLineResponse> lines) {

    /** What becomes of one stock entry. */
    public record StateChangePreviewLineResponse(Long stockEntryId, Ref product, Ref action,
            @Schema(description = "Of the transition.") BigDecimal yieldFactor,
            @Schema(description = "Of the transition.") TransitionDueMode dueMode,
            @Schema(description = "Of the transition; absent with KEEP.") @Nullable Integer dueDays,
            @Schema(description = "Absent: fresh.") @Nullable StockStateRef stateFrom, StockStateRef stateTo,
            @Schema(description = "How much of the entry changes its state.") StockAmountResponse takenAmount,
            @Schema(description = "What comes out, with its proposals.") DivisionPreviewPartResponse result,
            @Schema(description = "What stays in the entry. Absent: it changes as a whole.")
            @Nullable DivisionPreviewPartResponse rest) {
    }
}
