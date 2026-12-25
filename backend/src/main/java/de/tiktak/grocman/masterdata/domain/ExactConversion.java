package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * A converted amount that is not rounded and has no range: the amount and the path to the other unit, for a calculation
 * that goes on with it (FM-NU-5).
 */
record ExactConversion(BigDecimal amount, List<ConversionStep> steps) {

    /**
     * {@code value}, given for {@code reference} in the other unit, for this amount: exact, rounded once, half up, to
     * {@value UnitConverter#AMOUNT_SCALE} decimal places.
     *
     * @param reference greater than 0
     */
    BigDecimal scaled(BigDecimal value, BigDecimal reference) {
        return UnitConverter.follow(steps, value.multiply(amount), reference);
    }

    /**
     * What {@code portion}, an amount in the other unit, has of {@code value}, which belongs to this whole amount:
     * exact and rounded like {@link #scaled}. This amount is greater than 0.
     */
    BigDecimal shareOf(BigDecimal value, BigDecimal portion) {
        return UnitConverter.follow(UnitConverter.reversed(steps), value.multiply(portion), amount);
    }

    /** This amount in the other unit, rounded like {@link #scaled}. */
    BigDecimal rounded() {
        return scaled(BigDecimal.ONE, BigDecimal.ONE);
    }
}
