package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * An amount of stock as it is shown (FM-U-8, API-C-9): in the stock unit and, where {@link StockAmounts} finds one, in
 * a second unit that says more ("1500 g, 3 packs").
 */
public record StockAmount(BigDecimal amount, UnitSummary unit, @Nullable SecondAmount second) {

    /** The same amount in another unit of the product, rounded to 4 places. */
    public record SecondAmount(BigDecimal amount, UnitSummary unit) {
    }
}
