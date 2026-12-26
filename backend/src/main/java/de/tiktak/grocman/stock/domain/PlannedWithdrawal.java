package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A line of a withdrawal with the entries it takes from.
 *
 * @param requested the amount in the stock unit; {@code null} in a preview without an amount
 * @param available what the line could take at most, without what other lines take
 * @param takes every entry the line may take from, "use first" (FM-S-4)
 */
record PlannedWithdrawal(Asked asked, @Nullable BigDecimal requested, BigDecimal available,
        List<StockChoice.Take> takes) {

    /**
     * What a line asks for.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     * @param entry the entry it names; {@code null}: the entries are chosen
     * @param state the state it takes from; {@code null}: fresh
     * @param barcodeId the package that counts for the conversion
     * @param amount {@code null}: the whole entry, or none given yet
     */
    record Asked(String path, Product product, @Nullable StockEntry entry, @Nullable State state,
            @Nullable Long barcodeId, @Nullable BigDecimal amount, @Nullable Unit unit) {

        boolean isConvertible() {
            return amount != null && unit != null;
        }

        /** FM-ST-6: without a state only fresh stock. */
        boolean mayTakeFrom(StockEntry candidate) {
            return entry != null ? entry.equals(candidate)
                    : candidate.getProduct().equals(product) && isIn(state, candidate.getContent().state());
        }

        private static boolean isIn(@Nullable State wanted, @Nullable State actual) {
            return wanted == null ? actual == null : wanted.equals(actual);
        }
    }

    /** An amount taken from an entry, with its share of the amount entered (FM-U-5). */
    record Portion(StockEntry entry, BigDecimal amount, @Nullable EnteredAmount entered) {

        /** Two lines may take from one entry, which has one row: entered amounts of one unit add up, others do not. */
        Portion plus(Portion other) {
            boolean sameUnit = entered != null && other.entered != null
                    && entered.unit().equals(other.entered.unit());
            return new Portion(entry, amount.add(other.amount), sameUnit
                    ? stored(entered.amount().add(other.entered.amount()), entered.unit()) : null);
        }

        /** The amount 0 closes the entry (FM-S-2). */
        EntryChange toChange() {
            EntryContent content = entry.getContent();
            return new EntryChange.Change(entry, content.withAmount(content.amount().subtract(amount)), entered);
        }

        /** None for a share below the last decimal place or a sum the column does not hold. */
        private static @Nullable EnteredAmount stored(BigDecimal amount, Unit unit) {
            boolean fits = amount.precision() - amount.scale() <= EntryContent.AMOUNT_INTEGER_DIGITS;
            return amount.signum() > 0 && fits ? new EnteredAmount(amount, unit) : null;
        }
    }

    /** What is not there; 0 when the stock suffices. */
    BigDecimal missing() {
        return requested == null ? BigDecimal.ZERO : requested.subtract(available).max(BigDecimal.ZERO);
    }

    boolean isShort() {
        return missing().signum() > 0;
    }

    /** Why the line cannot be booked when it {@link #isShort}. */
    String shortageCode() {
        return asked.entry() == null ? ErrorCodes.INSUFFICIENT_STOCK : ErrorCodes.STOCK_AMOUNT_EXCEEDED;
    }

    /**
     * What is booked, one per entry. The shares of the amount entered are rounded so that together they are exactly
     * that amount.
     */
    List<Portion> portions() {
        List<Portion> portions = new ArrayList<>();
        BigDecimal taken = BigDecimal.ZERO;
        BigDecimal entered = BigDecimal.ZERO;
        for (StockChoice.Take take : takes.stream().filter(StockChoice.Take::isUsed).toList()) {
            taken = taken.add(take.amount());
            BigDecimal enteredUntilNow = asked.isConvertible() ? asked.amount().multiply(taken)
                    .divide(requested, EntryContent.AMOUNT_SCALE, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            portions.add(new Portion(take.entry(), take.amount(),
                    Portion.stored(enteredUntilNow.subtract(entered), asked.unit())));
            entered = enteredUntilNow;
        }
        return portions;
    }
}
