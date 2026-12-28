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
     * @param amount in the present stock unit, rounded once; {@code null}: nothing of what was used converts into it
     * @param notConverted what was booked in an earlier stock unit without a conversion (FM-U-6): in no way part of
     *     {@code amount}
     */
    public record Used(@Nullable BigDecimal amount, List<JournalTotals.UnitAmount> notConverted) {
    }
}
