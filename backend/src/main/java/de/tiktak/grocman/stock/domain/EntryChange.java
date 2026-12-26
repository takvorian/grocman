package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/** What a booking does to one stock entry; {@link StockLedger} turns each into one row (FM-BK-1). */
sealed interface EntryChange {

    /** The amount as entered (FM-U-5); {@code null} when nobody entered one for this entry. */
    @Nullable EnteredAmount entered();

    /**
     * A new entry: a purchase, a part split off, the result of a state change.
     *
     * @param origin the content of the entry it was taken from, so that its row says from where and which state it
     *     came; {@code null} when it came from outside
     */
    record Create(NewStockEntry entry, @Nullable EntryContent origin, @Nullable EnteredAmount entered)
            implements EntryChange {
    }

    /**
     * An existing entry, locked with {@link StockLedger#lock}; the amount 0 closes it.
     *
     * @param after its content after the booking
     */
    record Change(StockEntry entry, EntryContent after, @Nullable EnteredAmount entered) implements EntryChange {
    }
}
