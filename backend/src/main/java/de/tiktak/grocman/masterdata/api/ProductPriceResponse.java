package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.PriceSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price entry of a product (FM-PR-1).
 *
 * @param store absent: unknown
 * @param barcode the package; absent: unknown, or the barcode was deleted
 */
public record ProductPriceResponse(Long id, Long version, LocalDate date, @Nullable PriceStoreRef store,
        @Schema(description = "Price per unit, rounded to 4 decimal places.") BigDecimal pricePerUnit,
        @Schema(description = "The stock unit of the product when the price was recorded.") UnitRef unit,
        @Schema(description = "The price of packAmount in packUnit, as entered.") BigDecimal packPrice,
        BigDecimal packAmount, UnitRef packUnit,
        @Schema(description = "What packAmount is in unit, converted when the package was recorded; a conversion "
                + "changed later does not change it. pricePerUnit is packPrice divided by it. It has up to 10 decimal "
                + "places, more than an amount of the stock, because prices are calculated from it: one piece of a "
                + "pack of six is 0.1666666667 packs.") BigDecimal stockAmount,
        @Nullable PriceBarcodeRef barcode,
        @Schema(description = "Only MANUAL entries can be changed and deleted; every entry can be excluded.")
        PriceSource source,
        @Schema(description = "A special offer.") Boolean discounted,
        @Schema(description = "An outlier that does not count.") Boolean excluded, @Nullable String note,
        @Schema(description = "The stock transaction of the purchase that recorded the price (source PURCHASE); its "
                + "reversal deletes the entry.")
        @Nullable Long stockTransactionId) {

    /** A store with its colour, {@code #RRGGBB}. */
    public record PriceStoreRef(Long id, String name, String color) {
    }

    /** A barcode of the product. */
    public record PriceBarcodeRef(Long id, String barcode) {
    }
}
