package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** FM-CH-1: the day from which an entry must be chilled, by the rule of its product. */
final class ChillDates {

    private ChillDates() {
    }

    /** {@code null} without a rule or without the date the rule counts from. */
    static @Nullable LocalDate chillFrom(ShelfLife shelfLife, @Nullable LocalDate dueDate,
            @Nullable LocalDate purchasedOn) {
        return switch (shelfLife.chillMode()) {
            case NONE -> null;
            case DAYS_BEFORE_DUE -> dueDate == null ? null : dueDate.minusDays(shelfLife.chillDays());
            case DAYS_AFTER_PURCHASE -> purchasedOn == null ? null : purchasedOn.plusDays(shelfLife.chillDays());
        };
    }
}
