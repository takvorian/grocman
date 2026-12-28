package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * An exact value that need not have finitely many decimal places (1.00 for a pack of three): a calculation goes on with
 * it and is rounded once, at its end.
 *
 * @param divisor not 0
 */
record Quotient(BigDecimal dividend, BigDecimal divisor) {

    static final Quotient ZERO = new Quotient(BigDecimal.ZERO, BigDecimal.ONE);

    Quotient plus(Quotient other) {
        return divisor.compareTo(other.divisor) == 0 ? new Quotient(dividend.add(other.dividend), divisor)
                : new Quotient(dividend.multiply(other.divisor).add(other.dividend.multiply(divisor)),
                        divisor.multiply(other.divisor));
    }

    Quotient minus(Quotient other) {
        return plus(new Quotient(other.dividend.negate(), other.divisor));
    }

    Quotient times(BigDecimal factor) {
        return new Quotient(dividend.multiply(factor), divisor);
    }

    /** @param other not 0 */
    Quotient dividedBy(Quotient other) {
        return new Quotient(dividend.multiply(other.divisor), divisor.multiply(other.dividend));
    }

    boolean isZero() {
        return dividend.signum() == 0;
    }

    boolean isWhole() {
        return dividend.remainder(divisor).signum() == 0;
    }

    /** Rounded half up to {@code scale} decimal places. */
    BigDecimal rounded(int scale) {
        return dividend.divide(divisor, scale, RoundingMode.HALF_UP);
    }
}
