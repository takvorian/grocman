package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The last price of a product (FM-PR-5): the package it was seen for, and what follows for the present stock unit.
 *
 * <p>{@code pricePerUnit} is rounded and only to be shown. A value or a price proposal is calculated from the package:
 * {@link #priceOf}.
 *
 * @param priceId the entry it comes from
 * @param packPrice what {@code packAmount} of {@code packUnit} cost
 * @param pricePerUnit per {@code unit}, the present stock unit of the product
 * @param content what the package holds in {@code unit}, not rounded
 */
public record LastPrice(long priceId, LocalDate date, @Nullable RecordRef store, BigDecimal packPrice,
        BigDecimal packAmount, UnitSummary packUnit, BigDecimal pricePerUnit, UnitSummary unit,
        ExactConversion content, boolean discounted) {

    private static final int STEP_SCALE = 16;

    /** What the package holds in {@link #unit}, to be shown: rounded to 10 decimal places, without trailing zeros. */
    public BigDecimal stockAmount() {
        return ProductPrice.withoutTrailingZeros(content.rounded(ProductPrice.STOCK_AMOUNT_SCALE));
    }

    /**
     * The price of {@code amount} in {@link #unit}, calculated from the price of the package: exact, rounded once, half
     * up, to 4 decimal places.
     */
    public BigDecimal priceOf(BigDecimal amount) {
        return content.shareOf(packPrice, amount).rounded(ProductPrice.PRICE_SCALE);
    }

    /**
     * Likewise, for a sum that is rounded once at its end: with 16 decimal places a step of a calculation and never to
     * be shown (FM-S-7).
     */
    public BigDecimal unroundedPriceOf(BigDecimal amount) {
        return content.shareOf(packPrice, amount).rounded(STEP_SCALE);
    }
}
