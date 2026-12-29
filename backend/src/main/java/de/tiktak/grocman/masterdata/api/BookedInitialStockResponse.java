package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.InitialStockType;
import io.swagger.v3.oas.annotations.media.Schema;

/** The one booking that created the initial stock of a new product (FM-P-6). */
public record BookedInitialStockResponse(
        @Schema(description = "Read it with getStockTransaction, take it back with reverseStockTransaction.")
        Long transactionId, InitialStockType type) {
}
