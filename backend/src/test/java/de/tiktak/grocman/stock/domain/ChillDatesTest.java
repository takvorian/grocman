package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The day from which an entry must be chilled (FM-CH-1). */
class ChillDatesTest {

    private static final LocalDate DUE = LocalDate.of(2026, 3, 31);
    private static final LocalDate BOUGHT = LocalDate.of(2026, 3, 1);

    private static ShelfLife rule(ChillMode mode, Integer days) {
        return new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, mode, days);
    }

    @Test // FM-CH-1
    void ruleOfTheProduct_decides() {
        assertThat(ChillDates.chillFrom(rule(ChillMode.DAYS_BEFORE_DUE, 10), DUE, BOUGHT))
                .isEqualTo(LocalDate.of(2026, 3, 21));
        assertThat(ChillDates.chillFrom(rule(ChillMode.DAYS_AFTER_PURCHASE, 10), DUE, BOUGHT))
                .isEqualTo(LocalDate.of(2026, 3, 11));
        assertThat(ChillDates.chillFrom(rule(ChillMode.NONE, null), DUE, BOUGHT)).isNull();
    }

    @Test // FM-CH-1: without the date it counts from there is no day
    void withoutTheDate_thereIsNone() {
        assertThat(ChillDates.chillFrom(rule(ChillMode.DAYS_BEFORE_DUE, 10), null, BOUGHT)).isNull();
        assertThat(ChillDates.chillFrom(rule(ChillMode.DAYS_AFTER_PURCHASE, 10), DUE, null)).isNull();
    }

    private static EntryContent content(LocalDate dueDate, LocalDate chillFrom) {
        return new EntryContent(BigDecimal.ONE, null, mock(Location.class), dueDate, chillFrom, BOUGHT, null, false,
                null, null, null, null, null, null);
    }

    @Test // FM-CH-1 to FM-CH-3: a changed due date moves it, a removed one clears it, one that stays leaves it alone
    void following_countsFromAChangedDueDate() {
        LocalDate own = LocalDate.of(2026, 2, 2);
        ShelfLife beforeDue = rule(ChillMode.DAYS_BEFORE_DUE, 10);

        assertThat(ChillDates.following(beforeDue, content(DUE, own), DUE.plusDays(1)))
                .isEqualTo(LocalDate.of(2026, 3, 22));
        assertThat(ChillDates.following(beforeDue, content(null, own), DUE)).isEqualTo(LocalDate.of(2026, 3, 21));
        assertThat(ChillDates.following(beforeDue, content(DUE, own), null)).isNull();
        assertThat(ChillDates.following(beforeDue, content(DUE, own), DUE)).isEqualTo(own);
        assertThat(ChillDates.following(beforeDue, content(null, own), null)).isEqualTo(own);
        for (ShelfLife other : List.of(rule(ChillMode.NONE, null), rule(ChillMode.DAYS_AFTER_PURCHASE, 10))) {
            assertThat(ChillDates.following(other, content(DUE, own), DUE.plusDays(1))).isEqualTo(own);
        }
    }

    @Test // FM-CH-1: a date at the edge of the calendar cannot be stored
    void dayBeforeTheCalendar_isNone() {
        assertThat(ChillDates.chillFrom(rule(ChillMode.DAYS_BEFORE_DUE, 1), LocalDate.of(1900, 1, 1), null)).isNull();
    }
}
