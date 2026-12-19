package de.tiktak.grocman.keys.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** H9: assignments are inserted in the order of the stored names, as the unique index sorts them. */
class BookingTypeStorageOrderTest {

    @Test
    void ordersByTheStoredName() {
        TreeSet<BookingType> sorted = new TreeSet<>(new BookingTypeStorageOrder());
        sorted.add(BookingType.STATE_CHANGE);
        sorted.add(BookingType.PRODUCE);
        sorted.add(BookingType.CONSUME);

        assertThat(sorted).containsExactly(BookingType.CONSUME, BookingType.PRODUCE, BookingType.STATE_CHANGE);
    }
}
