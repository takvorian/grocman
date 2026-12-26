package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * An opening as requested (FM-BK-10). Without amount and unit the whole entry is opened.
 *
 * @param unit id or abbreviation (API-C-9)
 * @param locationId where the opened part goes; {@code null}: as {@code move} says
 * @param move {@code true}: to the consume location of the product, {@code false}: it stays, {@code null}: as the
 *     product says ({@code moveOnOpen})
 * @param freezingConfirmed see {@link TransferDraft.Line}
 * @param useDefaults what is left out gets its proposal; {@code false}: due date and location stay as they are
 */
public record OpeningDraft(BookingHead head, long stockEntryId, @Nullable BigDecimal amount, @Nullable String unit,
        @Nullable Long locationId, @Nullable Boolean move, @Nullable LocalDate dueDate, boolean freezingConfirmed,
        boolean useDefaults) {
}
