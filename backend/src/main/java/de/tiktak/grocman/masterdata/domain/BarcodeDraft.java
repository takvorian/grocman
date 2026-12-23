package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A barcode of a product as entered (FM-P-4, W04.4, W05.3).
 *
 * @param barcode the code, see {@link BarcodeCodes}
 * @param amount content of the package, greater than 0; together with {@code unitId} or neither
 * @param unitId unit of the content
 * @param storeId where the package is sold
 * @param lastPrice last price of the package (FM-PR-5)
 */
public record BarcodeDraft(String barcode, @Nullable BigDecimal amount, @Nullable Long unitId, @Nullable Long storeId,
        @Nullable BigDecimal lastPrice, @Nullable String note) {
}
