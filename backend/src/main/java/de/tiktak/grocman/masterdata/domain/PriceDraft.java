package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price as observed (FM-PR-1): {@code packPrice} was paid or asked for {@code packAmount} of a unit. The price per
 * stock unit follows from it.
 *
 * @param storeId where, as far as known
 * @param packPrice in the currency of the installation, without deposit; a discount on the item is included
 * @param packAmount greater than 0
 * @param productBarcodeId the package, as far as known; its content counts for the conversion (FM-U-3)
 * @param discounted a special offer
 */
public record PriceDraft(LocalDate date, @Nullable Long storeId, BigDecimal packPrice, BigDecimal packAmount,
        long packUnitId, @Nullable Long productBarcodeId, boolean discounted, @Nullable String note) {
}
