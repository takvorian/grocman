package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The amounts of a product (FM-P).
 *
 * @param quickConsumeAmount amount of the quick consumption (W19.2, A06.3), in the stock unit
 * @param minStockAmount minimum stock (FM-S-3), in the stock unit; only for products whose stock is tracked
 * @param tareWeight empty weight of the usual container in grams, proposed without container type (FM-CT-2)
 */
@Embeddable
public record ProductAmounts(
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal quickConsumeAmount,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal minStockAmount,
        @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE) @Nullable BigDecimal tareWeight) {

    ProductAmounts asStored() {
        return new ProductAmounts(StoredAmount.of(quickConsumeAmount), StoredAmount.of(minStockAmount),
                StoredAmount.of(tareWeight));
    }
}
