package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.stock.domain.BookingReferenceType;
import de.tiktak.grocman.stock.domain.BookingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** A line of the journal (FM-BK-18, W21.2): one row with the data of its transaction. */
public record JournalRowResponse(@Schema(description = "Id of the row.") Long id, Long transactionId,
        @Schema(description = "How many rows the transaction has; all of them: getStockTransaction.")
        Long transactionRows,
        BookingType type, @Nullable BookingKeyRef key, Instant occurredAt, Instant createdAt,
        @Schema(description = "Absent: booked by the system.") @Nullable Long userId,
        @Schema(description = "Absent also when the user was deleted.") @Nullable String userName,
        BookingSource source, @Nullable String note,
        @Schema(description = "What it belongs to, together with referenceId.")
        @Nullable BookingReferenceType referenceType, @Nullable Long referenceId,
        @Schema(description = "The transaction a REVERSAL undid.") @Nullable Long reversesTransactionId,
        @Schema(description = "The REVERSAL that undid this transaction.") @Nullable Long reversedByTransactionId,
        @Schema(description = "The time of that reversal.") @Nullable Instant reversedAt,
        @Schema(description = "Whether the transaction could be reversed when this was read: it is no reversal, was "
                + "not booked by an import, is not reversed, no later booking that still counts changed one of its "
                + "entries, and no change of the stock unit left another amount than it did.") Boolean reversible,
        StockBookingResponse booking) {
}
