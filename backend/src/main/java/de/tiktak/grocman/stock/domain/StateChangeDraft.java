package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * State changes as requested (FM-BK-15).
 *
 * @param useDefaults a due date and a location a line leaves out get their proposals; {@code false}: they stay as they
 *     are
 */
public record StateChangeDraft(BookingHead head, List<Line> lines, boolean useDefaults) {

    /**
     * One entry or a part of it. Without amount and unit everything there is.
     *
     * @param version of the entry as the user has seen it; {@code null}: whatever it is now
     * @param unit id or abbreviation (API-C-9)
     * @param result {@code null}: the amount times the yield factor of the transition (FM-ST-4)
     * @param freezingConfirmed the product goes into a freezer although it is not meant for one (FM-BK-12)
     */
    public record Line(long stockEntryId, @Nullable Long version, long actionId, @Nullable BigDecimal amount,
            @Nullable String unit, @Nullable Result result, EnteredDates dates, @Nullable Long locationId,
            boolean freezingConfirmed) {

        public Line(long stockEntryId, long actionId, @Nullable BigDecimal amount, @Nullable String unit,
                @Nullable Result result, @Nullable LocalDate dueDate, @Nullable Long locationId,
                boolean freezingConfirmed) {
            this(stockEntryId, null, actionId, amount, unit, result, EnteredDates.ofDueDate(dueDate), locationId,
                    freezingConfirmed);
        }
    }

    /** What came out. */
    public record Result(BigDecimal amount, String unit) {
    }
}
