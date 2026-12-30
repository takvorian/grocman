package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What there is of one product with what its page says beside the amounts (W04.1, W04.2).
 *
 * @param entries how many entries are in stock; used-up ones are none
 * @param opened how much of it is opened, 0: nothing
 * @param value rounded once for display, by the rules of the overview (FM-S-7); {@code null} when there is stock but no
 *     price is known for any of it
 * @param entriesAtLastPrice how many count with the last price of the product, for want of one of their own
 * @param entriesWithoutPrice how many count with 0 because no price is known
 */
public record ProductStockDetails(ProductStock stock, int entries, StockAmount opened, @Nullable BigDecimal value,
        long entriesAtLastPrice, long entriesWithoutPrice) {
}
