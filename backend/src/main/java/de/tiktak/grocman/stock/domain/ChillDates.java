package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.time.LocalDate;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** FM-CH-1: the day from which an entry must be chilled, by the rule of its product. */
final class ChillDates {

    private ChillDates() {
    }

    /**
     * {@code null} without a rule or without the date the rule counts from; a date at the very edge of the calendar has
     * no day to chill from either.
     */
    static @Nullable LocalDate chillFrom(ShelfLife shelfLife, @Nullable LocalDate dueDate,
            @Nullable LocalDate purchasedOn) {
        LocalDate day = switch (shelfLife.chillMode()) {
            case NONE -> null;
            case DAYS_BEFORE_DUE -> dueDate == null ? null : dueDate.minusDays(shelfLife.chillDays());
            case DAYS_AFTER_PURCHASE -> purchasedOn == null ? null : purchasedOn.plusDays(shelfLife.chillDays());
        };
        return day == null || TimePrecision.isStorable(day) ? day : null;
    }

    /**
     * FM-CH-1 to FM-CH-3: the day an entry in stock must be chilled from once its due date is {@code dueDate}. Only a
     * changed due date moves it, and only where the rule counts from the due date.
     */
    static @Nullable LocalDate following(ShelfLife shelfLife, EntryContent before, @Nullable LocalDate dueDate) {
        return following(shelfLife, before.dueDate(), before.chillFrom(), before.purchasedOn(), dueDate);
    }

    /** The same for stock from several entries, with the dates it has without a change (FM-BK-14). */
    static @Nullable LocalDate following(ShelfLife shelfLife, @Nullable LocalDate dueBefore,
            @Nullable LocalDate chillBefore, @Nullable LocalDate purchasedOn, @Nullable LocalDate dueDate) {
        return shelfLife.chillMode() != ChillMode.DAYS_BEFORE_DUE || Objects.equals(dueBefore, dueDate)
                ? chillBefore : chillFrom(shelfLife, dueDate, purchasedOn);
    }
}
