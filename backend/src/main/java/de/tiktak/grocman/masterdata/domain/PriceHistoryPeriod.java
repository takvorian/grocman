package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The periods a price history is shown for unless another one is asked for (FM-PR-6, W04.9). */
public enum PriceHistoryPeriod {
    SIX_MONTHS(6),
    ONE_YEAR(12),
    /** Every entry. */
    ALL(null);

    private final @Nullable Integer months;

    PriceHistoryPeriod(@Nullable Integer months) {
        this.months = months;
    }

    /** The first day of the period up to {@code today}, e.g. 25 June for 25 December; {@code null} for {@link #ALL}. */
    @Nullable LocalDate firstDay(LocalDate today) {
        return months == null ? null : today.minusMonths(months);
    }
}
