package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** FM-PR-6: the first day of the default periods. */
class PriceHistoryPeriodTest {

    @Test // FM-PR-6
    void firstDay_isTheSameDayMonthsAgo() {
        LocalDate today = LocalDate.of(2026, 12, 25);

        assertThat(PriceHistoryPeriod.SIX_MONTHS.firstDay(today)).isEqualTo("2026-06-25");
        assertThat(PriceHistoryPeriod.ONE_YEAR.firstDay(today)).isEqualTo("2025-12-25");
        assertThat(PriceHistoryPeriod.ALL.firstDay(today)).isNull();
    }

    @Test // FM-PR-6: a day the earlier month does not have
    void firstDay_isTheLastDayOfAShorterMonth() {
        assertThat(PriceHistoryPeriod.SIX_MONTHS.firstDay(LocalDate.of(2026, 8, 31))).isEqualTo("2026-02-28");
        assertThat(PriceHistoryPeriod.ONE_YEAR.firstDay(LocalDate.of(2028, 2, 29))).isEqualTo("2027-02-28");
    }
}
