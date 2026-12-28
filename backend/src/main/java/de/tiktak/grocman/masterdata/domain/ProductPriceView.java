package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price entry as read after the transaction (FM-PR-1).
 *
 * @param pricePerUnit per {@code unit}, the stock unit of the product when the price was recorded
 * @param packPrice what {@code packAmount} of {@code packUnit} cost
 * @param stockAmount what {@code packAmount} was in {@code unit} when the package was recorded, without trailing zeros
 * @param stockTransactionId the purchase it comes from (FM-PR-2)
 */
public record ProductPriceView(long id, long version, LocalDate date, @Nullable StoreRef store,
        BigDecimal pricePerUnit, UnitSummary unit, BigDecimal packPrice, BigDecimal packAmount, UnitSummary packUnit,
        BigDecimal stockAmount, @Nullable BarcodeRef barcode, PriceSource source, boolean discounted, boolean excluded,
        @Nullable String note, @Nullable Long stockTransactionId) {

    /** A store with the colour of its line in the chart (W04.9). */
    public record StoreRef(long id, String name, String color) {
    }

    /** A barcode of the product. */
    public record BarcodeRef(long id, String barcode) {
    }

    static ProductPriceView of(ProductPrice price) {
        Store store = price.getStore();
        ProductBarcode barcode = price.getProductBarcode();
        return new ProductPriceView(price.getId(), price.getVersion(), price.getPriceDate(),
                store == null ? null : new StoreRef(store.getId(), store.getName(), store.getColor()),
                price.getPricePerUnit(), UnitSummary.of(price.getUnit()), price.getPackPrice(), price.getPackAmount(),
                UnitSummary.of(price.getPackUnit()), ProductPrice.withoutTrailingZeros(price.getStockAmount()),
                barcode == null ? null : new BarcodeRef(barcode.getId(), barcode.getBarcode()), price.getSource(),
                price.isDiscounted(), price.isExcluded(), price.getNote(),
                price.getStockTransactionId());
    }
}
