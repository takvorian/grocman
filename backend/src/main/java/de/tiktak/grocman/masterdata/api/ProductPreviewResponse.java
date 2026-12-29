package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What createProduct would create now (W05.4). */
public record ProductPreviewResponse(
        @Schema(description = "The units an amount of the product could be entered in that is of no package, in the "
                + "order and by the rules of listProductUnits.") List<UnitRef> units,
        @Schema(description = "Likewise for an amount of the package of each of barcodes, in their order.")
        List<PreviewedBarcodeResponse> barcodes,
        @Schema(description = "Absent without initialStock in the request.")
        @Nullable InitialStockPreviewResponse initialStock) {

    /** A barcode of the new product. */
    public record PreviewedBarcodeResponse(String barcode, List<UnitRef> units) {
    }

    /** The booking of the initial stock (FM-P-6). */
    public record InitialStockPreviewResponse(Instant occurredAt,
            @Schema(description = "The key the booking would get: the one asked for, else the shipped 'initial "
                    + "stock'; never the default key. Absent: none.") @Nullable Ref key,
            @Schema(description = "The creation is refused without a key.") Boolean keyRequired,
            @Schema(description = "As in initialStock, in its order.") List<InitialStockPreviewLineResponse> lines) {
    }

    /** A line with its proposals; what is absent has none. */
    public record InitialStockPreviewLineResponse(@Nullable BigDecimal amount, @Nullable UnitRef unit,
            @Schema(description = "Absent as long as no amount is given.") @Nullable StockAmountResponse stockAmount,
            @Schema(description = "Absent: the creation needs one.") @Nullable Ref location,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
            @Nullable BigDecimal price,
            @Schema(description = "Price of one stock unit, rounded for display.") @Nullable BigDecimal pricePerUnit,
            @Nullable Ref store, Boolean opened, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Nullable Ref containerType, @Nullable BigDecimal tareWeight, @Nullable String note,
            @Schema(description = "It gets into a freezer although the product is not freezable: the creation needs "
                    + "confirmNotFreezable.") Boolean notFreezable) {
    }
}
