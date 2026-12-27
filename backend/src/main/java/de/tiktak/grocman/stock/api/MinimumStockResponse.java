package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** The minimum stock of a product (FM-S-3), all amounts in its stock unit. */
public record MinimumStockResponse(BigDecimal amount,
        @Schema(description = "What counts towards it, whatever the filter: all states and the stock of child "
                + "products, also past a best-before date; without entries past their use-by date (discard) and "
                + "without opened entries if the product says so.") BigDecimal available,
        @Schema(description = "0 when there is enough.") BigDecimal missing,
        @Schema(description = "There is stock of a child product that does not convert into the stock unit and is not "
                + "counted.") Boolean incomplete) {
}
