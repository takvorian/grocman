package de.tiktak.grocman.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** What is in stock of a product in one state (FM-ST-5). */
public record StateAmountResponse(@Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
        StockAmountResponse stockAmount) {
}
