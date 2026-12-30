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

    /**
     * What {@code portion}, an amount in the other unit, has of {@code value}, which belongs to this whole amount; not
     * rounded. This amount is greater than 0.
     */
    Quotient shareOf(BigDecimal value, BigDecimal portion) {
        return UnitConverter.followExactly(UnitConverter.reversed(steps), value.multiply(portion), amount);
    }

    /** How often {@code portion}, an amount above 0 in the other unit, is in this amount. */
    Quotient dividedBy(BigDecimal portion) {
        return UnitConverter.followExactly(steps, amount, portion);
    }

    /** This amount in the other unit, rounded half up to {@code scale} decimal places. */
    BigDecimal rounded(int scale) {
        return UnitConverter.followExactly(steps, amount, BigDecimal.ONE).rounded(scale);
    }

    /** Whether it is {@code other}, without any rounding. */
    boolean isExactly(BigDecimal other) {
        Quotient converted = UnitConverter.followExactly(steps, amount, BigDecimal.ONE);
        return converted.dividend().compareTo(other.multiply(converted.divisor())) == 0;
    }

    /** The same amount given in the unit that {@code first} converts from: it takes that step before the others. */
    ExactConversion startingWith(ConversionStep first) {
        return new ExactConversion(amount, Stream.concat(Stream.of(first), steps.stream()).toList());
    }
}
