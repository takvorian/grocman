package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the journal shows (FM-BK-18); {@code null} and an empty list mean "any".
 *
 * @param from first moment, inclusive, of the time of the booking (FM-BK-5)
 * @param before end of the period, exclusive
 * @param locationId where the stock was before or after the booking: a transfer is found at both locations (W21.2)
 * @param reversed {@code true}: only rows of transactions that were reversed; {@code false}: only those that were not
 * @param reversal {@code true}: only rows of reversals; {@code false}: none of them
 * @param transactionId only the rows of this transaction
 */
public record JournalFilter(@Nullable Instant from, @Nullable Instant before, List<BookingType> types,
        @Nullable Long keyId, @Nullable Long productId, @Nullable Long locationId, @Nullable Long userId,
        @Nullable BookingSource source, @Nullable Boolean reversed, @Nullable Boolean reversal,
        @Nullable Long transactionId) {

    public JournalFilter {
        types = List.copyOf(types);
    }

    JournalFilter withPeriod(@Nullable Instant newFrom, @Nullable Instant newBefore) {
        return new JournalFilter(newFrom, newBefore, types, keyId, productId, locationId, userId, source, reversed,
                reversal, transactionId);
    }
}
