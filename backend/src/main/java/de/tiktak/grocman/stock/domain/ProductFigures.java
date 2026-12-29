package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The key figures of a product (W04.2).
 *
 * @param averagePrice {@code null}: not asked for
 * @param lastPurchase {@code null}: never bought, or every purchase was reversed
 */
public record ProductFigures(RecordRef product, ProductStockDetails stock, @Nullable AveragePrice averagePrice,
        @Nullable LastPurchase lastPurchase, ProductUsage usage) {

    /**
     * The mean of the price history of the product over its default period (FM-PR-6).
     *
     * @param from first day; {@code null}: no beginning
     * @param to last day
     * @param price per {@code unit}, the present stock unit; {@code null}: no price counts
     * @param count how many prices count
     * @param notComparable how many do not because they do not convert into the present stock unit
     * @param readable the same in a unit it can be read in (D46), often this one; {@code null}: no price counts
     */
    public record AveragePrice(@Nullable LocalDate from, LocalDate to, UnitSummary unit, @Nullable BigDecimal price,
            int count, int notComparable, @Nullable ReadablePrice readable) {
    }

    /**
     * A mean in a unit it can be read in.
     *
     * @param count how many prices count; more than in the stock unit, where some may be too small to be shown
     */
    public record ReadablePrice(UnitSummary unit, BigDecimal price, int count) {
    }
}
