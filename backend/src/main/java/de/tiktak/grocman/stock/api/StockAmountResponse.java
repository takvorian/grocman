package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** An amount of stock (FM-U-8, API-C-9): in the stock unit, and in a second unit where there is one. */
public record StockAmountResponse(
        @Schema(description = "In the stock unit of the product.") BigDecimal amount, UnitRef unit,
        @Schema(description = "The same amount in the purchase unit of the product, else in its consume unit: the "
                + "first that is not the stock unit and into which it converts. Absent: neither does.")
        @Nullable SecondAmountResponse second) {

    /** An amount in another unit, rounded to 4 places. */
    public record SecondAmountResponse(BigDecimal amount, UnitRef unit) {
    }
}
