package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** FM-S-4: which entries are used first, and what is left of them for the next line. */
class StockChoiceTest {

    private static final LocalDate EARLY = LocalDate.of(2026, 1, 1);
    private static final LocalDate LATE = LocalDate.of(2026, 6, 1);

    private static StockEntry entry(long id, boolean opened, @Nullable LocalDate dueDate,
            @Nullable LocalDate purchasedOn, String amount) {
        StockEntry entry = new StockEntry(new NewStockEntry(null, new EntryContent(new BigDecimal(amount), null, null,
                dueDate, null, purchasedOn, null, opened, null, null, null, null), null, null, null, null));
        ReflectionTestUtils.setField(entry, "id", id);
        return entry;
    }

    private static StockEntry entry(long id, boolean opened, @Nullable LocalDate dueDate,
            @Nullable LocalDate purchasedOn) {
        return entry(id, opened, dueDate, purchasedOn, "10");
    }

    private static List<Long> order(List<StockEntry> entries) {
        return new StockChoice(entries).take(_ -> true, BigDecimal.ZERO).stream().map(take -> take.entry().getId())
                .toList();
    }

    @Test // FM-S-4: every criterion decides only where all before it are equal, whatever order the entries come in
    void order_isOpenedThenDueDateThenPurchaseDateThenId() {
        List<StockEntry> entries = new ArrayList<>(List.of(
                entry(19, true, EARLY, LATE),
                entry(18, true, LATE, EARLY),
                entry(17, true, null, EARLY), // opened comes before every date
                entry(16, false, EARLY, EARLY),
                entry(14, false, EARLY, LATE),
                entry(15, false, EARLY, LATE), // only the id differs
                entry(13, false, EARLY, null), // an unknown purchase date comes last
                entry(12, false, LATE, EARLY),
                entry(11, false, null, EARLY), // never expires: last
                entry(9, false, null, null),
                entry(10, false, null, null)));
        List<Long> expected = entries.stream().map(StockEntry::getId).toList();

        Random random = new Random(4);
        for (int round = 0; round < 50; round++) {
            Collections.shuffle(entries, random);
            assertThat(order(entries)).isEqualTo(expected);
        }
    }

    @Test // FM-S-2: a used up entry is never chosen
    void closedEntries_areLeftOut() {
        StockEntry closed = entry(1, true, EARLY, EARLY);
        closed.apply(closed.getContent().withAmount(BigDecimal.ZERO), Instant.EPOCH);

        assertThat(order(List.of(closed, entry(2, false, null, null)))).containsExactly(2L);
    }

    @Test // FM-BK-8: the next entry follows when one does not suffice; the last one keeps its rest
    void amount_isTakenFromOneEntryAfterTheOther() {
        StockEntry first = entry(1, false, EARLY, null, "2.5");
        StockEntry second = entry(2, false, LATE, null, "4");
        StockEntry third = entry(3, false, null, null, "4");
        StockChoice choice = new StockChoice(List.of(third, second, first));

        List<StockChoice.Take> takes = choice.take(_ -> true, new BigDecimal("3"));

        assertThat(takes).extracting(StockChoice.Take::entry).containsExactly(first, second, third);
        assertThat(takes.get(0).amount()).isEqualByComparingTo("2.5");
        assertThat(takes.get(1).amount()).isEqualByComparingTo("0.5");
        assertThat(takes.get(2).isUsed()).isFalse();
        assertThat(choice.left(second)).isEqualByComparingTo("3.5");
    }

    @Test // FM-BK-8: what one line took is not there for the next one
    void lines_neverCountTheSameStockTwice() {
        StockChoice choice = new StockChoice(List.of(entry(1, false, null, null), entry(2, false, null, null)));

        choice.take(entry -> entry.getId() == 1, new BigDecimal("7"));

        assertThat(choice.available(_ -> true)).isEqualByComparingTo("13");
        choice.take(_ -> true, new BigDecimal("99")); // as much as there is, never more
        assertThat(choice.available(_ -> true)).isZero();
    }
}
