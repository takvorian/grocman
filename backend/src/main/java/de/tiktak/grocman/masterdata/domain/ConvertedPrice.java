package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * A price entry seen from another unit (FM-PR-5, FM-PR-6).
 *
 * @param content what the package holds, on its way from the recorded stock unit to the other unit
 * @param exact the price of one other unit, not rounded
 */
record ConvertedPrice(ExactConversion content, Quotient exact) {

    /** The price of one other unit as it is shown. */
    BigDecimal perUnit() {
        return exact.rounded(ProductPrice.PRICE_SCALE);
    }
}
