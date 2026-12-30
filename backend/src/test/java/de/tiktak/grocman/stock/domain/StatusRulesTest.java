package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationType;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The status of an entry on every edge of its dates (FM-S-3, FM-S-6, FM-CH-2, FM-CH-3, D35). */
class StatusRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);
    private static final StatusRules RULES = new StatusRules(TODAY, 5, 2, 3);

    private static OpenEntry entry(@Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, LocationType type,
            boolean opened) {
        return new OpenEntry(1, 2, null, 3, type, "cellar", null, BigDecimal.ONE, dueDate, chillFrom, opened, null,
                null);
    }

    @ParameterizedTest // FM-S-3: today it is still good; the lead time counts to its last day, by kind of date
    @CsvSource({"BEST_BEFORE, -1, EXPIRED", "BEST_BEFORE, 0, EXPIRING", "BEST_BEFORE, 5, EXPIRING",
        "BEST_BEFORE, 6,", "USE_BY, -1, EXPIRED", "USE_BY, 0, EXPIRING", "USE_BY, 2, EXPIRING", "USE_BY, 3,"})
    void dueDate_decidesExpiredAndExpiring(DueType dueType, int daysAhead, @Nullable StockStatus expected) {
        OpenEntry entry = entry(TODAY.plusDays(daysAhead), null, LocationType.NORMAL, false);

        if (expected == null) {
            assertThat(RULES.of(entry, dueType)).isEmpty();
        } else {
            assertThat(RULES.of(entry, dueType)).containsExactly(expected);
        }
    }

    @ParameterizedTest // FM-S-6: only a use-by date that has passed is a reason to throw stock away
    @CsvSource({"USE_BY, -1, true", "USE_BY, 0, false", "BEST_BEFORE, -1, false"})
    void discard_isForPassedUseByDates(DueType dueType, int daysAhead, boolean discard) {
        assertThat(RULES.isToDiscard(entry(TODAY.plusDays(daysAhead), null, LocationType.COOLING, false), dueType))
                .isEqualTo(discard);
    }

    @ParameterizedTest // FM-CH-2, FM-CH-3: from the lead time on, only in a normal location
    @CsvSource({"NORMAL, 3, true", "NORMAL, 4, false", "NORMAL, 0, true", "NORMAL, -9, true", "COOLING, 0, false",
        "FREEZER, 0, false"})
    void chillFrom_countsOnlyInNormalLocations(LocationType type, int daysAhead, boolean toChill) {
        assertThat(RULES.of(entry(null, TODAY.plusDays(daysAhead), type, false), DueType.USE_BY)
                .contains(StockStatus.TO_CHILL)).isEqualTo(toChill);
    }

    private static EntryContent content(@Nullable BigDecimal amount, @Nullable LocationType type) {
        Location location = type == null ? null : new Location(new LocationDraft("cellar", null, type, true), 0);
        return new EntryContent(amount, null, location, TODAY.minusDays(1), TODAY, null, null, true, null, null, null,
                null, null, null);
    }

    @Test // FM-BK-16, FM-S-3: a content that is not booked yet is judged by the same rules
    void contentToBe_hasTheStatusItWouldHave() {
        assertThat(RULES.of(content(BigDecimal.ONE, LocationType.NORMAL), DueType.BEST_BEFORE))
                .containsExactly(StockStatus.EXPIRED, StockStatus.TO_CHILL, StockStatus.OPENED);
        assertThat(RULES.of(content(null, null), DueType.BEST_BEFORE)).as("found, amount and location missing")
                .containsExactly(StockStatus.EXPIRED, StockStatus.OPENED);
        assertThat(RULES.of(content(BigDecimal.ZERO, LocationType.NORMAL), DueType.BEST_BEFORE)).isEmpty();
    }

    @Test // D35: without a date nothing expires and nothing is thrown away
    void entryWithoutDates_hasNoStatus() {
        OpenEntry entry = entry(null, null, LocationType.NORMAL, false);

        assertThat(RULES.of(entry, DueType.USE_BY)).isEmpty();
        assertThat(RULES.isToDiscard(entry, DueType.USE_BY)).isFalse();
    }

    @Test // FM-S-3: everything that is true is said, except that what has expired is not expiring as well
    void statuses_occurTogether() {
        assertThat(RULES.of(entry(TODAY.minusDays(1), TODAY, LocationType.NORMAL, true), DueType.BEST_BEFORE))
                .containsExactly(StockStatus.EXPIRED, StockStatus.TO_CHILL, StockStatus.OPENED);
    }
}
