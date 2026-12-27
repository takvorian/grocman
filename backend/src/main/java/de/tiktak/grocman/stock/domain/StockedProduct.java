package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What the status of a product and the filters of the overview need of it, read without loading the product (Q-NF-1).
 *
 * @param nameKey comparison key of the name
 * @param groupKey comparison key of the name of its product group
 */
public record StockedProduct(long id, String nameKey, ProductKind kind, boolean active, boolean stockTracked,
        boolean openedCountsAsMissing, @Nullable BigDecimal minStockAmount, DueType dueType,
        @Nullable Long parentProductId, long stockUnitId, @Nullable Long productGroupId, @Nullable String groupKey) {

    /**
     * Whether it can be missing: a product that is no longer used (FM-P-8) or whose stock is not kept (FM-P-3) is not,
     * even where entries of it are left.
     */
    boolean isWatched() {
        return active && stockTracked;
    }

    /** Whether it is out of stock when there is nothing of it: only food, a dish is cooked and not bought (FM-CK-9). */
    boolean canBeOutOfStock() {
        return isWatched() && kind == ProductKind.FOOD;
    }

    /** FM-CK-9: a dish has no minimum stock, whatever is stored. */
    boolean hasMinimum() {
        return isWatched() && kind != ProductKind.DISH && minStockAmount != null && minStockAmount.signum() > 0;
    }
}
