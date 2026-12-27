package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The one place that proposes a due date for opened, frozen and thawed stock (FM-BK-10, FM-BK-12). */
final class DueDates {

    private DueDates() {
    }

    /**
     * Freezing stops the clock of an opened package: in a freezer opening changes nothing. Thawing sets the due date
     * from its day; without days for that the due date stays. What is open when it is thawed keeps no longer than if it
     * were opened that day: the earlier of the two counts, so the days after opening alone never put off an earlier due
     * date. Elsewhere only the booking that opens it counts, so that a date given afterwards stays. A rule without days
     * changes nothing, and a product that never expires has no rules (D35).
     *
     * @param usual the due date without these rules; {@code null}: none
     * @param open whether it is open after the booking
     * @param openedNow the day this booking opens it; {@code null}: it does not
     * @param day the day of the booking
     */
    static @Nullable LocalDate proposal(ShelfLife shelfLife, @Nullable LocalDate usual, FreezerPassage passage,
            boolean open, @Nullable LocalDate openedNow, LocalDate day) {
        if (shelfLife.neverExpires()) {
            return usual;
        }
        return switch (passage) {
            case NONE -> opened(shelfLife, usual, openedNow);
            case FREEZING -> after(day, shelfLife.dueDaysAfterFreezing(), usual);
            case FROZEN -> usual;
            case THAWING -> opened(shelfLife, after(day, shelfLife.dueDaysAfterThawing(), usual), open ? day : null);
        };
    }

    private static @Nullable LocalDate after(LocalDate day, @Nullable Integer days, @Nullable LocalDate otherwise) {
        return days == null ? otherwise : day.plusDays(days);
    }

    /** FM-BK-10: opening never makes anything keep longer. */
    private static @Nullable LocalDate opened(ShelfLife shelfLife, @Nullable LocalDate usual,
            @Nullable LocalDate since) {
        if (since == null || shelfLife.dueDaysAfterOpen() == null) {
            return usual;
        }
        LocalDate limit = since.plusDays(shelfLife.dueDaysAfterOpen());
        return usual != null && usual.isBefore(limit) ? usual : limit;
    }
}
