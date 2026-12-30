package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import org.jspecify.annotations.Nullable;

/**
 * The stock of a product in another stock unit (FM-U-6), worked out but not stored.
 *
 * @param refusal why the stock cannot follow: {@link ErrorCodes#STOCK_UNIT_NOT_CONVERTIBLE} or
 *     {@link ErrorCodes#STOCK_UNIT_OUT_OF_RANGE}; {@code null}: it can
 * @param store stores the converted stock, once the product has its new unit; the caller flushes
 */
public record ConvertedStock(@Nullable String refusal, Runnable store) {

    /** Stock that cannot be converted. */
    public static ConvertedStock refused(String code) {
        return new ConvertedStock(code, () -> {
            throw new IllegalStateException("The stock cannot be converted: " + code);
        });
    }
}
