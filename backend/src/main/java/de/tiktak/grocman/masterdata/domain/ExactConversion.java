package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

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

    /** This amount converted further along the path of {@code next}, which starts in the other unit. */
    ExactConversion followedBy(ExactConversion next) {
        return new ExactConversion(amount.multiply(next.amount()),
                Stream.concat(steps.stream(), next.steps().stream()).toList());
    }
}
