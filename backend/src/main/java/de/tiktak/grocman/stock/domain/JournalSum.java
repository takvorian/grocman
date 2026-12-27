package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.BookingType;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The rows of one booking type in one stock unit, added up by the database (FM-BK-18).
 *
 * @param amount signed
 * @param value signed and exact, not rounded; {@code null} when no row has a price
 * @param priced how many of the rows have a price
 */
public record JournalSum(BookingType type, long unitId, BigDecimal amount, @Nullable BigDecimal value, long rows,
        long priced) {
}
