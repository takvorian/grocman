package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.JournalFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The filters of the journal, its sums and its export (FM-BK-18); absent means "any". */
public record JournalListFilter(
        @Schema(description = "Only bookings at or after this moment (occurredAt). For a period of days send the "
                + "first moment of the first day in the time zone of the installation.")
        @Nullable Instant from,
        @Schema(description = "Only bookings before this moment. For a period of days send the first moment of the day "
                + "after the last one. PERIOD_REVERSED when it lies before from.")
        @Nullable Instant before,
        @Schema(description = "Only bookings of these types; repeatable.")
        @Nullable List<BookingType> type,
        @Schema(description = "Only bookings with this key.") @Nullable Long keyId,
        @Schema(description = "Only rows of this product.") @Nullable Long productId,
        @Schema(description = "Only rows whose stock was at this location before or after the booking.")
        @Nullable Long locationId,
        @Schema(description = "Only bookings of this user; the choices: listStockJournalUsers.") @Nullable Long userId,
        @Schema(description = "Only bookings from this source.") @Nullable BookingSource source,
        @Schema(description = "Only bookings that were (true) or were not (false) reversed.")
        @Nullable Boolean reversed,
        @Schema(description = "Only reversals (true), or none of them (false). Together with reversed=false: only what "
                + "counts.")
        @Nullable Boolean reversal,
        @Schema(description = "Only the rows of this transaction; an unknown id finds nothing.")
        @Nullable Long transactionId) {

    JournalFilter toFilter() {
        return new JournalFilter(from, before, type == null ? List.of() : type, keyId, productId, locationId, userId,
                source, reversed, reversal, transactionId);
    }
}
