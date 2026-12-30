package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What counts in the sums of the journal (FM-BK-18). */
class JournalPartTest {

    /** The types that count nowhere, on purpose: they move or divide stock; a reversal takes its booking out. */
    private static final Set<BookingType> NOWHERE = EnumSet.of(BookingType.OPEN, BookingType.TRANSFER,
            BookingType.SPLIT, BookingType.MERGE, BookingType.STATE_CHANGE, BookingType.REVERSAL);

    @ParameterizedTest // FM-BK-18: a new booking type must be given a sum, or be named above
    @EnumSource
    void everyType_countsOrIsNamedAsCountingNowhere(BookingType type) {
        assertThat(JournalPart.countedTypes().contains(type)).isNotEqualTo(NOWHERE.contains(type));
        for (boolean created : new boolean[] {true, false}) {
            assertThat(JournalPart.of(type, created, 1) == JournalPart.NOWHERE).isEqualTo(NOWHERE.contains(type));
        }
    }

    @ParameterizedTest // FM-IMP-3, FM-BK-18: the household received imported stock on another day
    @EnumSource
    void everySourceCounts_exceptTheImportOfTheStock(BookingSource source) {
        assertThat(JournalPart.countedSources().contains(source)).isEqualTo(source != BookingSource.IMPORT_STOCK);
    }

    @Test // FM-BK-16, FM-BK-18
    void rows_countWhereTheyBelong() {
        assertThat(JournalPart.of(BookingType.PURCHASE, true, 1)).isEqualTo(JournalPart.RECEIPT);
        assertThat(JournalPart.of(BookingType.PRODUCE, true, 1)).isEqualTo(JournalPart.RECEIPT);
        assertThat(JournalPart.of(BookingType.INVENTORY, true, 1)).as("found").isEqualTo(JournalPart.RECEIPT);
        assertThat(JournalPart.of(BookingType.INVENTORY, false, 1)).isEqualTo(JournalPart.INCREASE);
        assertThat(JournalPart.of(BookingType.INVENTORY, false, -1)).isEqualTo(JournalPart.DECREASE);
        assertThat(JournalPart.of(BookingType.INVENTORY, false, 0)).as("dates only").isEqualTo(JournalPart.NOWHERE);
        assertThat(JournalPart.of(BookingType.CONSUME, false, -1)).isEqualTo(JournalPart.CONSUMPTION);
        assertThat(JournalPart.of(BookingType.SPOIL, false, -1)).isEqualTo(JournalPart.SPOILAGE);
    }
}
