package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * A price entry seen from another unit (FM-PR-5, FM-PR-6).
 *
 * @param content what the package holds, on its way from the recorded stock unit to the other unit
 * @param perUnit the price of one other unit
 */
record ConvertedPrice(ExactConversion content, BigDecimal perUnit) {
}
