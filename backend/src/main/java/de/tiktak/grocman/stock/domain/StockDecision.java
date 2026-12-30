package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What an import does with a stock entry of another system (FM-IMP-3).
 *
 * @param amount in the stock unit of the product, rounded once; {@code null} when nothing is imported
 * @param pricePerUnit of one stock unit ({@link EntryPrice})
 * @param priceRefused the other system has a price that cannot be stored: an entry that is there keeps its own
 * @param changedInSource of an entry that is kept: the other system has another amount than at the last import
 */
public record StockDecision(Kind kind, SourceStock source, @Nullable BigDecimal amount,
        @Nullable BigDecimal pricePerUnit, boolean priceRefused, boolean changedInSource) {

    /** What becomes of it. */
    public enum Kind {
        CREATE,
        CHANGE,
        UNCHANGED,
        /** Something was booked on the entry in GrocMan: it stays as it is (D84). */
        BOOKED_ON,
        /** As {@link #BOOKED_ON}, and the other system has just as much. */
        BOOKED_ON_EQUAL,
        /** Entries that are there already are not to be changed. */
        LEFT_ALONE,
        /** No conversion leads from the unit of the other system to the stock unit (FM-U-4). */
        NOT_CONVERTIBLE,
        /** The amount is rounded to 0. */
        TOO_SMALL,
        /** Too large to be stored in the stock unit, or in another unit so small that nothing is left. */
        AMOUNT_NOT_STORABLE
    }

    static StockDecision without(Kind kind, SourceStock source, boolean changedInSource) {
        return new StockDecision(kind, source, null, null, false, changedInSource);
    }

    StockDecision as(Kind otherKind) {
        return new StockDecision(otherKind, source, amount, pricePerUnit, priceRefused, changedInSource);
    }

    /** Whether something is booked. */
    public boolean isBooked() {
        return kind == Kind.CREATE || kind == Kind.CHANGE;
    }
}
