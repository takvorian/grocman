package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What was used up of a product in a period (W04.2).
 *
 * @param from first day
 * @param to last day
 * @param unit the present stock unit of the product
 */
public record ProductUsage(LocalDate from, LocalDate to, UnitSummary unit, Used consumption, Used spoilage) {

    /**
     * @param amount in the present stock unit, rounded once; 0: nothing was booked; {@code null}: all of it is in
     *     {@code notConverted}
     * @param notConverted what was booked in an earlier stock unit and has no conversion (FM-U-6), or of which all
     *     together would be rounded to 0: in no way part of {@code amount}
     */
    public record Used(@Nullable BigDecimal amount, List<JournalTotals.UnitAmount> notConverted) {
    }
}
