package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The rows of one booking type and of the {@link JournalPart#countedSources} in one stock unit and with one barcode
 * that count alike, added up by the database (FM-BK-18); where, says {@link JournalPart}.
 *
 * @param entryCreated whether the rows created their entries
 * @param sign of the amount of every row: -1, 0 or 1
 * @param productBarcodeId what the entries of the rows were bought with; their packages convert as it says
 * @param amount signed
 * @param value signed and exact, not rounded; {@code null} when no row has a price
 * @param priced how many of the rows have a price
 */
public record JournalSum(BookingType type, boolean entryCreated, int sign, long unitId,
        @Nullable Long productBarcodeId, BigDecimal amount, @Nullable BigDecimal value, long rows, long priced) {

    JournalPart part() {
        return JournalPart.of(type, entryCreated, sign);
    }
}
