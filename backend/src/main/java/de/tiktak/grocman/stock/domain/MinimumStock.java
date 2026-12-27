package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;

/**
 * How the stock of a product compares with its minimum stock (FM-S-3), in its stock unit.
 *
 * @param amount the minimum stock, above 0
 * @param available what counts towards it: all states, the stock of child products included (FM-P-2),
 *     without what is past its use-by date
 * @param incomplete there is stock of a child product that does not convert into the stock unit and is not counted
 *     (FM-U-4: nothing is guessed)
 */
public record MinimumStock(BigDecimal amount, BigDecimal available, boolean incomplete) {

    boolean isBelow() {
        return available.compareTo(amount) < 0;
    }

    /** What is missing (FM-SH-8); 0 when there is enough. */
    public BigDecimal missing() {
        return amount.subtract(available).max(BigDecimal.ZERO);
    }
}
