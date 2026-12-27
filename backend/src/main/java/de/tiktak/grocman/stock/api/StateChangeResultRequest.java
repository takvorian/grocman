package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** The amount that comes out of a state change (FM-ST-4). */
public record StateChangeResultRequest(@NotNull @Positive @Amount BigDecimal amount,
        @Schema(description = StockApi.UNIT_RULE)
        @NotNull @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit) {
}
