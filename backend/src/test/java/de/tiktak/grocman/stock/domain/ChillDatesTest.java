package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.time.LocalDate;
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
}
