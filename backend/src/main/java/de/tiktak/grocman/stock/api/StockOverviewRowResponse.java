package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.stock.domain.StockStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A row of the stock overview (W03.2): a product with those of its entries that match the filter. */
public record StockOverviewRowResponse(Ref product, ProductKind kind, @Nullable Ref productGroup,
        @Schema(description = "The tags of the product.") List<BookingKeyRef> tags,
        @Schema(description = "false: the product is no longer used.") Boolean active,
        @Schema(description = "false: no stock is kept of the product any more; it takes no new stock.")
        Boolean stockTracked,
        @Schema(description = "Those of the product (BELOW_MIN, OUT_OF_STOCK) and of the entries of this row.")
        List<StockStatus> statuses,
        @Schema(description = "Of the entries of this row, in all states. The second amount is this "
                + "sum converted as a whole: in packages of the barcode if all entries have the same one, else as the "
                + "product converts it. It need not be the sum of the second amounts of the entries, whose packages "
                + "may differ.") StockAmountResponse stockAmount,
        @Schema(description = "stockAmount by state, fresh first.") List<StateAmountResponse> amountsByState,
        @Schema(description = "Everything there is of the product, whatever the filter.")
        StockAmountResponse totalAmount,
        @Schema(description = "Absent: no minimum stock, as always for a dish.")
        @Nullable MinimumStockResponse minimumStock,
        @Schema(description = "The earliest of the entries of this row; absent: none expires.")
        @Nullable LocalDate dueDate,
        @Schema(description = "The earliest of the entries of this row that lie in a location of type NORMAL.")
        @Nullable LocalDate chillFrom,
        @Schema(description = "What the entries of this row are worth, added up and rounded once to 4 places.")
        BigDecimal value,
        @Schema(description = "By due date. With grouped=false exactly one; empty: there is nothing of the product.")
        List<StockedEntryResponse> entries) {

    /** An amount in one state. */
    public record StateAmountResponse(@Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
            StockAmountResponse stockAmount) {
    }
}
