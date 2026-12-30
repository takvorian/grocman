package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.stock.domain.BookingReferenceType;
import de.tiktak.grocman.stock.domain.BookingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A stock transaction with its rows (FM-BK-1). */
public record StockTransactionResponse(Long id, BookingType type, @Nullable BookingKeyRef key, Instant occurredAt,
        Instant createdAt, @Schema(description = "Absent: booked by the system.") @Nullable Long userId,
        @Schema(description = "Absent also when the user was deleted.") @Nullable String userName,
        BookingSource source, @Nullable String note,
        @Schema(description = "What it belongs to, together with referenceId.")
        @Nullable BookingReferenceType referenceType, @Nullable Long referenceId,
        @Schema(description = "The transaction a REVERSAL undid.") @Nullable Long reversesTransactionId,
        @Schema(description = "The REVERSAL that undid this transaction.") @Nullable Long reversedByTransactionId,
        List<StockBookingResponse> rows) {
}
