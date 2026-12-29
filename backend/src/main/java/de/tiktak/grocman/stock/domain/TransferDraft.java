package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A transfer as requested (FM-BK-11).
 *
 * @param useDefaults a due date a line leaves out gets its proposal; {@code false}: it stays as it is
 */
public record TransferDraft(BookingHead head, List<Line> lines, boolean useDefaults) {

    /**
     * One entry or a part of it. Without amount and unit everything there is.
     *
     * @param version of the entry as the user has seen it; {@code null}: whatever it is now
     * @param unit id or abbreviation (API-C-9)
     * @param freezingConfirmed the product goes into a freezer although it is not meant for one (FM-BK-12)
     */
    public record Line(long stockEntryId, @Nullable Long version, @Nullable BigDecimal amount, @Nullable String unit,
            long locationId, EnteredDates dates, boolean freezingConfirmed) {

        public Line(long stockEntryId, @Nullable BigDecimal amount, @Nullable String unit, long locationId,
                @Nullable LocalDate dueDate, boolean freezingConfirmed) {
            this(stockEntryId, null, amount, unit, locationId, EnteredDates.ofDueDate(dueDate), freezingConfirmed);
        }
    }
}
