package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * What a dialog needs of the product behind a scanned code (A00.10, A01.4), without loading the product.
 *
 * @param active an inactive product is found too: its packages may still be in the house (FM-P-8)
 * @param stockTracked {@code false}: nothing can be booked (FM-P-3)
 * @param purchaseUnit {@code null}: bought in the stock unit; {@code consumeUnit} likewise
 */
public record ScannedProduct(long id, String name, boolean active, boolean stockTracked, @Nullable Long pictureFileId,
        UnitSummary stockUnit, @Nullable UnitSummary purchaseUnit, @Nullable UnitSummary consumeUnit) {

    static ScannedProduct of(Product product) {
        Unit purchaseUnit = product.getPurchaseUnit();
        Unit consumeUnit = product.getConsumeUnit();
        return new ScannedProduct(product.getId(), product.getName(), product.isActive(),
                product.getBehaviour().stockTracked(), product.getPictureFileId(),
                UnitSummary.of(product.getStockUnit()), purchaseUnit == null ? null : UnitSummary.of(purchaseUnit),
                consumeUnit == null ? null : UnitSummary.of(consumeUnit));
    }
}
