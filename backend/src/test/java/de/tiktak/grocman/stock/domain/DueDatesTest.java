package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The due date of opened, frozen and thawed stock (FM-BK-10, FM-BK-12, D35). */
class DueDatesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    private static ShelfLife shelfLife(Integer open, Integer freezing, Integer thawing) {
        return new ShelfLife(DueType.USE_BY, false, null, open, freezing, thawing, ChillMode.NONE, null);
    }

    @ParameterizedTest // days counted from 10 March; an empty rule changes nothing
    @CsvSource({
        // passage, open, freezing, thawing, usual, opened, expected
        "NONE, 5, 90, 2, 2026-06-01, false, 2026-06-01",
        "NONE, 5, 90, 2, 2026-06-01, true, 2026-03-15",
        "NONE, 5, 90, 2, 2026-03-15, true, 2026-03-15",
        "NONE, 5, 90, 2, 2026-03-12, true, 2026-03-12",
        "NONE, 5, 90, 2, , true, 2026-03-15",
        "NONE, 0, 90, 2, 2026-06-01, true, 2026-03-10",
        "NONE, , 90, 2, 2026-06-01, true, 2026-06-01",
        "FREEZING, 5, 90, 2, 2026-03-12, false, 2026-06-08",
        "FREEZING, 5, 90, 2, , true, 2026-06-08",
        "FREEZING, 5, , 2, 2026-06-01, true, 2026-03-15",
        "FREEZING, , , , , false, ",
        "THAWING, 5, 90, 2, 2026-06-01, false, 2026-03-12",
        "THAWING, 5, 90, 2, 2026-06-01, true, 2026-03-12",
        "THAWING, 1, 90, 2, 2026-06-01, true, 2026-03-11",
        "THAWING, 5, 90, , 2026-06-01, false, 2026-06-01"})
    void proposal_followsTheRulesOfTheProduct(FreezerPassage passage, Integer open, Integer freezing,
            Integer thawing, LocalDate usual, boolean opened, LocalDate expected) {
        assertThat(DueDates.proposal(shelfLife(open, freezing, thawing), usual, passage, opened ? DAY : null, DAY))
                .isEqualTo(expected);
    }

    @Test // D35: none, whatever else is maintained; a date the stock already has stays
    void productThatNeverExpires_getsNoDueDate() {
        ShelfLife endless = new ShelfLife(DueType.USE_BY, true, 1, 1, 1, 1, ChillMode.NONE, null);

        for (FreezerPassage passage : FreezerPassage.values()) {
            assertThat(DueDates.proposal(endless, null, passage, DAY, DAY)).isNull();
            assertThat(DueDates.proposal(endless, DAY, passage, DAY, DAY)).isEqualTo(DAY);
        }
    }
}
